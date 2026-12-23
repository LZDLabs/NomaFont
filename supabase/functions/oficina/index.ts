// Fila de APKs. O app faz o pedido e acompanha; a máquina do GitHub pega, cria e entrega.
// Do app (chave pública): criar {pedido, anterior?, segredoAnterior?} e ver {id, segredo}.
// Da máquina (identidade assinada pelo GitHub, sem senha guardada): pegar, passo, enviar, fim, chave e modelo.
import { createClient } from "npm:@supabase/supabase-js@2";
import { createRemoteJWKSet, jwtVerify } from "npm:jose@5";

const REPO = "LZDLabs/NomaFont";
const RAMO = "claude/jolly-turing-fu09zj";
// A cota grátis dos modelos é da conta inteira.
const POR_DIA = 12;
const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
const caixa = db.storage.from("oficina");
const github = createRemoteJWKSet(new URL("https://token.actions.githubusercontent.com/.well-known/jwks"));
const UUID = /^[0-9a-f-]{36}$/;

const json = (o: unknown, status = 200) => new Response(JSON.stringify(o), { status, headers: { "Content-Type": "application/json" } });
const erro = (status: number, error: string) => json({ error }, status);

async function daMaquina(req: Request) {
  const token = req.headers.get("x-oficina");
  if (!token) return false;
  try {
    const { payload } = await jwtVerify(token, github, { issuer: "https://token.actions.githubusercontent.com", audience: "noma-oficina" });
    return payload.repository === REPO && payload.ref === `refs/heads/${RAMO}` &&
      ["workflow_dispatch", "push"].includes(String(payload.event_name));
  } catch {
    return false;
  }
}

async function chamarMaquina() {
  const token = Deno.env.get("GITHUB_TOKEN_OFICINA")?.trim();
  if (!token) return false;
  const r = await fetch(`https://api.github.com/repos/${REPO}/actions/workflows/oficina.yml/dispatches`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, Accept: "application/vnd.github+json", "User-Agent": "noma-oficina" },
    body: JSON.stringify({ ref: RAMO }),
  });
  if (!r.ok) console.error("github", r.status, (await r.text()).slice(0, 300));
  return r.ok;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return erro(405, "Use POST.");
  const b = await req.json().catch(() => null);
  if (!b || typeof b !== "object") return erro(400, "Pedido inválido.");

  if (b.acao === "criar") {
    const pedido = typeof b.pedido === "string" ? b.pedido.trim() : "";
    if (pedido.length < 3 || pedido.length > 4000) return erro(400, "Pedido vazio ou grande demais.");
    let anterior = null;
    if (UUID.test(b.anterior ?? "") && UUID.test(b.segredoAnterior ?? "")) {
      const { data } = await db.from("oficina_pedidos").select("id").eq("id", b.anterior).eq("segredo", b.segredoAnterior).eq("estado", "pronto").maybeSingle();
      anterior = data?.id ?? null;
    }
    const { count } = await db.from("oficina_pedidos").select("id", { count: "exact", head: true }).gt("criado", new Date(Date.now() - 86_400_000).toISOString());
    if ((count ?? 0) >= POR_DIA) return erro(429, "A oficina já fez muitos apps hoje. Tente amanhã.");
    if (!Deno.env.get("GITHUB_TOKEN_OFICINA")) return erro(503, "A oficina ainda não foi ligada: falta a chave do GitHub no Supabase.");
    const { data, error } = await db.from("oficina_pedidos").insert({ pedido, anterior }).select("id, segredo").single();
    if (error) return erro(500, "Não consegui guardar o pedido.");
    if (!await chamarMaquina()) {
      await db.from("oficina_pedidos").delete().eq("id", data.id);
      return erro(502, "O GitHub não aceitou ligar a máquina. Confira a chave dele no Supabase.");
    }
    return json(data);
  }

  if (b.acao === "ver") {
    if (!UUID.test(b.id ?? "") || !UUID.test(b.segredo ?? "")) return erro(400, "Pedido inválido.");
    const { data } = await db.from("oficina_pedidos").select("estado, passos, nome, pacote, erro").eq("id", b.id).eq("segredo", b.segredo).maybeSingle();
    if (!data) return erro(404, "Esse pedido não existe mais.");
    if (data.estado !== "pronto") return json(data);
    const { data: apk } = await caixa.createSignedUrl(`${b.id}/app.apk`, 3600);
    const { data: foto } = await caixa.createSignedUrl(`${b.id}/tela.png`, 3600);
    return json({ ...data, apk: apk?.signedUrl, foto: foto?.signedUrl });
  }

  if (!await daMaquina(req)) return erro(403, "Só a máquina da oficina pode fazer isso.");
  switch (b.acao) {
    case "pegar": {
      const { data, error } = await db.rpc("oficina_pegar");
      if (error) return erro(500, error.message);
      const p = data?.[0];
      if (!p) return json({});
      const fonte = p.anterior ? (await caixa.createSignedUrl(`${p.anterior}/fonte.zip`, 3600)).data?.signedUrl : null;
      return json({ id: p.id, pedido: p.pedido, fonte, forte: !!Deno.env.get("GEMINI_API_KEY") });
    }
    case "passo":
      await db.rpc("oficina_passo", { quem: b.id, texto: String(b.texto) });
      return json({});
    case "enviar": {
      if (!UUID.test(b.id ?? "") || !["app.apk", "fonte.zip", "tela.png"].includes(b.arquivo)) return erro(400, "Arquivo inválido.");
      const { data, error } = await caixa.createSignedUploadUrl(`${b.id}/${b.arquivo}`, { upsert: true });
      return error ? erro(500, error.message) : json({ url: data.signedUrl });
    }
    case "fim":
      await db.from("oficina_pedidos").update({
        estado: b.erro ? "falhou" : "pronto", erro: b.erro ? String(b.erro).slice(0, 500) : null, nome: b.nome, pacote: b.pacote, mudado: new Date().toISOString(),
      }).eq("id", b.id);
      return json({});
    // A mesma chave assina todos os apps; sem ela uma versão nova não instala por cima da antiga.
    case "chave": {
      if (typeof b.nova === "string") {
        const { error } = await caixa.upload("chave.txt", b.nova, { upsert: false });
        if (error) return erro(409, "A chave já existe.");
      }
      const { data } = await caixa.download("chave.txt");
      return json({ chave: data ? await data.text() : null });
    }
    // Escrever um app inteiro passa do tempo máximo de uma função; a máquina fala direto com o modelo.
    case "modelo":
      return json({ chave: Deno.env.get("GEMINI_API_KEY")?.trim() });
  }
  return erro(400, "Ação desconhecida.");
});

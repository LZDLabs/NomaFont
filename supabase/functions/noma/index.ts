// Ponte entre o app e a Groq: guarda a chave (GROQ_API_KEY) fora do APK e limita o que pode ser pedido.
// Entrada: {messages: [{role, content}], think: boolean, model?: um de MODELS, para a CLI da oficina}. Saída: uma linha JSON por pedaço,
// {"r": raciocínio}, {"t": texto}, {"end": motivo} no fim ou {"error": mensagem}.
// Num erro 429, "wait" diz em quantos segundos a cota volta.

// Cada modelo tem sua própria cota grátis; o segundo entra quando a do primeiro acaba.
const MODELS = ["openai/gpt-oss-120b", "openai/gpt-oss-20b"];
const MAX_CHARS = 16_000;
// Cota grátis por minuto, somando o que entra e o que pode sair.
const TOKENS_PER_MINUTE = 7_800;
const ROLES = new Set(["system", "user", "assistant"]);

type Message = { role: string; content: string };

function fail(status: number, error: string, wait?: number) {
  return new Response(JSON.stringify({ error, wait }), { status, headers: { "Content-Type": "application/json" } });
}

function valid(messages: unknown): messages is Message[] {
  return Array.isArray(messages) && messages.length > 0 && messages.length <= 60 &&
    messages.every((m) => m && ROLES.has(m.role) && typeof m.content === "string") &&
    messages.reduce((n, m) => n + m.content.length, 0) <= MAX_CHARS;
}

// Converte o formato da Groq (SSE) no formato do app.
function simplify() {
  const decoder = new TextDecoder(), encoder = new TextEncoder();
  let rest = "";
  return new TransformStream<Uint8Array, Uint8Array>({
    transform(chunk, out) {
      const lines = (rest + decoder.decode(chunk, { stream: true })).split("\n");
      rest = lines.pop()!;
      for (const line of lines) {
        const data = line.startsWith("data:") ? line.slice(5).trim() : "";
        if (!data || data === "[DONE]") continue;
        const event = JSON.parse(data);
        const choice = event.choices?.[0];
        const send = (o: unknown) => out.enqueue(encoder.encode(JSON.stringify(o) + "\n"));
        if (event.error) send({ error: "A nuvem interrompeu a resposta." });
        if (choice?.delta?.reasoning) send({ r: choice.delta.reasoning });
        if (choice?.delta?.content) send({ t: choice.delta.content });
        if (choice?.finish_reason) send({ end: choice.finish_reason });
      }
    },
  });
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return fail(405, "Use POST.");
  const key = Deno.env.get("GROQ_API_KEY")?.trim();
  if (!key) return fail(503, "Falta configurar a chave da Groq no Supabase.");
  const body = await req.json().catch(() => null);
  if (!valid(body?.messages)) return fail(400, "Pedido inválido ou grande demais.");
  const messages = body.messages.map(({ role, content }: Message) => ({ role, content }));
  const input = messages.reduce((n: number, m: Message) => n + m.content.length, 0) / 3.4;
  const room = Math.min(6_000, Math.floor(TOKENS_PER_MINUTE - input));
  let wait = Infinity;

  for (const model of MODELS.includes(body.model) ? [body.model] : MODELS) {
    const answer = await fetch("https://api.groq.com/openai/v1/chat/completions", {
      method: "POST",
      headers: { Authorization: `Bearer ${key}`, "Content-Type": "application/json" },
      signal: req.signal,
      body: JSON.stringify({
        model,
        messages,
        stream: true,
        temperature: 0.6,
        max_completion_tokens: room,
        reasoning_effort: body.think ? "medium" : "low",
        include_reasoning: true,
      }),
    }).catch(() => null);
    if (answer?.ok && answer.body) {
      return new Response(answer.body.pipeThrough(simplify()), { headers: { "Content-Type": "application/x-ndjson" } });
    }
    const detail = await answer?.text();
    console.error(model, answer?.status, detail?.slice(0, 500));
    if (answer?.status === 429) wait = Math.min(wait, Number(answer.headers.get("retry-after")) || 60);
    if (answer?.status === 401) return fail(502, "A chave da Groq não foi aceita.");
  }
  if (wait === Infinity) return fail(502, "A nuvem não respondeu. Tente de novo.");
  return fail(429, "A cota grátis da nuvem acabou por agora. Tente mais tarde.", Math.ceil(wait));
});

"""Do lado da máquina: pega o pedido no Supabase, cria o app com a CLI e entrega."""
import base64, io, json, os, pathlib, re, secrets, shutil, subprocess, tempfile, time, traceback, urllib.error, urllib.request, zipfile

PULAR = {"build", ".gradle", ".kotlin"}

class Oficina:
    def __init__(self, noma):
        self.noma, self._token, self._quando = noma, None, 0

    def token(self):
        # A identidade que o GitHub assina vale poucos minutos.
        if time.time() - self._quando > 200:
            req = urllib.request.Request(os.environ["ACTIONS_ID_TOKEN_REQUEST_URL"] + "&audience=noma-oficina",
                headers={"Authorization": "Bearer " + os.environ["ACTIONS_ID_TOKEN_REQUEST_TOKEN"]})
            self._token, self._quando = json.load(urllib.request.urlopen(req, timeout=30))["value"], time.time()
        return self._token

    def abrir(self, espera=60, **corpo):
        req = urllib.request.Request(self.noma.NUVEM + "oficina", json.dumps(corpo).encode(),
            {"Authorization": "Bearer " + self.noma.chave(), "x-oficina": self.token(), "Content-Type": "application/json"})
        return urllib.request.urlopen(req, timeout=espera)

    def chamar(self, **corpo): return json.load(self.abrir(**corpo))

    def enviar(self, id, arquivo, dados, tipo):
        url = self.chamar(acao="enviar", id=id, arquivo=arquivo)["url"]
        urllib.request.urlopen(urllib.request.Request(url, dados, {"Content-Type": tipo}, method="PUT"), timeout=300).read()

    def preparar_chave(self, pasta):
        """A primeira vez cria a chave de assinatura; depois usa sempre a mesma."""
        texto = self.chamar(acao="chave")["chave"]
        if not texto:
            senha, arq = secrets.token_hex(24), pasta / "nova.p12"
            subprocess.run(["keytool", "-genkeypair", "-keystore", arq, "-storetype", "PKCS12", "-storepass:env", "SENHA", "-alias", "noma",
                "-keyalg", "RSA", "-keysize", "3072", "-validity", "18000", "-dname", "CN=Noma"], check=True, capture_output=True, env={**os.environ, "SENHA": senha})
            texto = self.chamar(acao="chave", nova=senha + "\n" + base64.b64encode(arq.read_bytes()).decode())["chave"]
        senha, dados = texto.split("\n", 1)
        print("::add-mask::" + senha, flush=True)
        (pasta / "noma.p12").write_bytes(base64.b64decode(dados))
        os.environ.update(NOMA_CHAVE=str(pasta / "noma.p12"), NOMA_CHAVE_SENHA=senha, NOMA_CHAVE_NOME="noma")

FORTES = ["gemini-3.8-flash", "gemini-flash-latest", "gemini-flash-lite-latest"]

def modelo_forte(chave):
    """Devolve a função que pergunta ao Gemini, tentando o próximo modelo quando a cota de um acaba."""
    print("::add-mask::" + chave, flush=True)
    def perguntar(sistema, texto, foto=None):
        partes = ([{"inlineData": {"mimeType": "image/png", "data": foto}}] if foto else []) + [{"text": texto}]
        corpo = json.dumps({"systemInstruction": {"parts": [{"text": sistema}]}, "contents": [{"role": "user", "parts": partes}],
            "generationConfig": {"maxOutputTokens": 60000}}).encode()
        for n, modelo in enumerate(FORTES):
            try:
                return urllib.request.urlopen(urllib.request.Request(
                    f"https://generativelanguage.googleapis.com/v1beta/models/{modelo}:streamGenerateContent?alt=sse",
                    corpo, {"x-goog-api-key": chave, "Content-Type": "application/json"}), timeout=400)
            except urllib.error.HTTPError as e:
                print("modelo", modelo, e.code, flush=True)
                if n == len(FORTES) - 1: raise
    return perguntar

def ligar_android():
    """Liga o Android de teste em segundo plano, enquanto o app é escrito."""
    sdk = os.environ["ANDROID_HOME"]
    imagem = "system-images;android-34;default;x86_64"
    # Sem isto o avdmanager grava numa pasta e o emulador procura em outra.
    os.environ["ANDROID_AVD_HOME"] = avd = os.path.expanduser("~/.android/avd"); os.makedirs(avd, exist_ok=True)
    comando = f"""exec >/tmp/android.log 2>&1
yes | {sdk}/cmdline-tools/latest/bin/sdkmanager --install emulator platform-tools '{imagem}' | tail -5
echo no | {sdk}/cmdline-tools/latest/bin/avdmanager create avd -f -n teste -k '{imagem}' -d pixel_6
exec {sdk}/emulator/emulator -avd teste -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3000"""
    subprocess.Popen(["bash", "-c", comando], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

def zipar(pasta):
    saida = io.BytesIO()
    with zipfile.ZipFile(saida, "w", zipfile.ZIP_DEFLATED) as z:
        for p in pasta.rglob("*"):
            if p.is_file() and not PULAR & set(p.relative_to(pasta).parts): z.write(p, p.relative_to(pasta))
    return saida.getvalue()

def atender(noma):
    of, ligado = Oficina(noma), False
    while True:
        pedido = of.chamar(acao="pegar")
        if not pedido: print("fila vazia"); return
        # O repositório é público: o texto do pedido não vai para o registro.
        tem_forte = pedido.get("forte")
        id = pedido["id"]; print("pedido", id, flush=True)
        def avisar(texto):
            print("•", re.sub(r":.*", "", texto), flush=True)
            try: of.chamar(acao="passo", id=id, texto=texto)
            except OSError: pass
        noma.avisar = avisar
        noma.forte = tem_forte and modelo_forte(of.chamar(acao="modelo")["chave"])
        try:
            avisar("Ligando o computador do Noma")
            tmp = pathlib.Path(tempfile.mkdtemp()); of.preparar_chave(tmp)
            if not ligado: ligar_android(); ligado = True
            pasta = tmp / "app"
            if pedido["pedido"] == "#exemplo": noma.forte = None; apk = noma.exemplo(pasta)
            elif pedido.get("fonte"):
                with zipfile.ZipFile(io.BytesIO(urllib.request.urlopen(pedido["fonte"], timeout=120).read())) as z: z.extractall(pasta)
                apk = noma.mudar(pedido["pedido"], pasta)
            else: apk = noma.criar(pedido["pedido"], pasta)
            plano = json.loads((pasta / "plano.json").read_text())
            avisar("Enviando para o celular")
            of.enviar(id, "app.apk", apk.read_bytes(), "application/vnd.android.package-archive")
            of.enviar(id, "fonte.zip", zipar(pasta), "application/zip")
            if (pasta / "tela.png").exists(): of.enviar(id, "tela.png", (pasta / "tela.png").read_bytes(), "image/png")
            of.chamar(acao="fim", id=id, nome=plano["nome"], pacote="br.noma." + noma.apelido(plano["nome"]))
        except Exception as e:
            print("falhou:", type(e).__name__, *(f"{f.name}:{f.lineno}" for f in traceback.extract_tb(e.__traceback__)), flush=True)
            of.chamar(acao="fim", id=id, erro=str(e) if isinstance(e, noma.Falha) else "a oficina teve um problema: " + type(e).__name__)

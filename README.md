# Noma

Assistente de IA para Android. A pessoa escolhe onde ele pensa:

- **Nuvem:** rápido e sem download. As mensagens passam pelo Supabase e pela Groq, dentro da cota grátis da conta.
- **No celular:** baixa o modelo uma vez e funciona sem internet; nada sai do aparelho.

Ele também escreve programas em Python e C, executa no próprio celular, mostra o resultado e tenta corrigir quando falha. Pela nuvem, cria apps Android nativos e entrega o APK pronto para instalar.

## Como funciona

| Parte | Onde |
|---|---|
| Telas | `MainActivity.kt` e `res/layout/` |
| Conversa, modelo carregado e resposta em andamento | `NomaApp.kt` |
| Download e conferência do modelo (SHA-256) | `ModelStore.kt` |
| Lista de modelos | `Model.kt` |
| Personalidade do Noma | `SYSTEM_PROMPT` em `Chat.kt` |
| Motor da IA no celular | `app/src/main/cpp/`, sobre o llama.cpp |
| Conversa com a nuvem | `Cloud.kt` e `supabase/functions/noma/` |
| Onde os programas rodam | `Sandbox.kt`, `cpp/box/` e `assets/boot.py` |
| Apps criados pelo Noma | `AppKit.kt`, `AppActivity.kt`, `assets/kit.css`, `assets/kit.js` e `assets/apps.txt` |
| Pedido, acompanhamento e instalação do APK | `Workbench.kt` |
| Computador do Noma: a CLI `noma` | `oficina/` e `.github/workflows/oficina.yml` |
| Fila de pedidos e entrega | `supabase/functions/oficina/` e `supabase/migrations/` |
| Ferramentas salvas e pacotes do PyPI | `Workshop.kt` |

Os programas rodam num processo isolado do Android: sem internet, sem acesso aos arquivos do app e com limite de 20 segundos. Só dá para instalar pacotes escritos inteiramente em Python (o numpy, por exemplo, não serve).

Os apps em HTML abrem num WebView sem internet. O visual vem do kit (`kit.css` e `kit.js`), que entra em todo app. Antes de entregar, o Noma abre o app escondido e, se houver erro de JavaScript, refaz.

## Nuvem

A função `noma` precisa do segredo `GROQ_API_KEY` no projeto do Supabase (Edge Functions → Secrets). A chave nunca vai para o APK nem para este repositório. A cota é da conta inteira, não de cada pessoa.

Os modelos não foram treinados por nós; são abertos:

| No app | Modelo | Download | RAM do celular |
|---|---|---|---|
| Esperto | Qwen3.5 2B | 1,3 GB | 4 GB ou mais |
| Programador | Qwen3.5 4B | 2,7 GB | 8 GB ou mais |
| Gênio | Gemma 4 E2B | 3,1 GB | 8 GB ou mais |

Na nuvem: gpt-oss-120b e, quando a cota dele acaba, gpt-oss-20b. Todos podem errar. O Qwen2.5 0.5B e o Qwen3.5 0.8B foram testados e ficaram de fora: erravam até cumprimentos.

## Oficina: do pedido ao APK

O celular só manda o pedido e baixa o resultado. O trabalho acontece numa máquina do GitHub Actions, com a CLI `noma`:

1. O app chama a função `oficina`, que guarda o pedido e liga a máquina.
2. A CLI planeja o app, escreve o Kotlin sobre `oficina/base`, compila e corrige os erros.
3. Abre o app num Android virtual, olha a foto da tela para melhorar o visual e assina o APK.
4. O APK, o código e a foto vão para uma pasta particular do Supabase; o celular baixa e instala.

A máquina prova quem é com a identidade assinada pelo próprio GitHub (OIDC), então não há senha guardada neste repositório. O texto dos pedidos não aparece no registro público.

Segredos no Supabase (Edge Functions → Secrets):

| Nome | Para quê |
|---|---|
| `GITHUB_TOKEN_OFICINA` | Ligar a máquina. Token *fine-grained*, só deste repositório, com *Actions: Read and write* |
| `GEMINI_API_KEY` | Modelo que escreve os apps. Sem ele a CLI usa o gpt-oss, que raramente termina um app nativo |

Para usar à mão:

```bash
cd oficina
./noma exemplo /tmp/gotas          # app de referência, sem gastar IA
./noma criar "app de treino" /tmp/treino
```

## Compilar

Precisa de JDK 17 ou mais novo e do Android SDK com `platforms;android-36`, `build-tools;36.0.0`, `ndk;29.0.14206865` e `cmake;3.31.6`.

```bash
export ANDROID_HOME=~/Android/Sdk
./gradlew testDebugUnitTest lintDebug assembleDebug
```

O APK sai em `app/build/outputs/apk/debug/`. Ele só instala em celulares de 64 bits (arm64) com Android 8 ou mais novo. Para o emulador, acrescente `-PabiX86`.

## Testar o motor no PC

```bash
cmake -S app/src/main/cpp -B build/pc -G Ninja -DCMAKE_BUILD_TYPE=Release
ninja -C build/pc engine_test
build/pc/engine_test caminho/do/modelo.gguf
```

## Testar a área isolada num aparelho

```bash
./gradlew assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w dev.lzlabs.noma.test/dev.lzlabs.noma.SandboxCheck
```

## Licenças de terceiros

- [llama.cpp](https://github.com/ggml-org/llama.cpp): MIT
- [Qwen3.5 2B](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF), [Qwen3.5 4B](https://huggingface.co/unsloth/Qwen3.5-4B-GGUF) e [Gemma 4 E2B](https://huggingface.co/unsloth/gemma-4-E2B-it-GGUF): Apache 2.0
- [TinyCC](https://github.com/TinyCC/tinycc): LGPL 2.1, numa biblioteca separada (`libnomatcc.so`)
- [Python 3.13](https://www.python.org/): PSF, na compilação para Android da [Chaquopy](https://chaquo.com/chaquopy/) (MIT)

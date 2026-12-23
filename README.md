# Noma

Assistente de IA para Android que roda **dentro do celular**: depois de baixar o modelo uma vez, funciona sem internet, sem servidor e sem custo por mensagem. As conversas ficam só no aparelho.

## Como funciona

| Parte | Onde |
|---|---|
| Telas | `MainActivity.kt` e `res/layout/` |
| Conversa, modelo carregado e resposta em andamento | `NomaApp.kt` |
| Download e conferência do modelo (SHA-256) | `ModelStore.kt` |
| Lista de modelos | `Model.kt` |
| Personalidade do Noma | `SYSTEM_PROMPT` em `Chat.kt` |
| Motor da IA | `app/src/main/cpp/`, sobre o llama.cpp |

Os modelos não foram treinados por nós; são abertos:

| No app | Modelo | Download | RAM do celular |
|---|---|---|---|
| Esperto | Qwen3.5 2B | 1,3 GB | 4 GB ou mais |
| Gênio | Gemma 4 E2B | 3,1 GB | 8 GB ou mais |

Os dois podem errar. O Qwen2.5 0.5B e o Qwen3.5 0.8B foram testados e ficaram de fora: erravam até cumprimentos.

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

## Licenças de terceiros

- [llama.cpp](https://github.com/ggml-org/llama.cpp): MIT
- [Qwen3.5 2B](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF) e [Gemma 4 E2B](https://huggingface.co/unsloth/gemma-4-E2B-it-GGUF): Apache 2.0

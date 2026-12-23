plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val abis = listOf("arm64-v8a") + if (project.hasProperty("abiX86")) listOf("x86_64") else emptyList()
val ndk = "29.0.14206865"
val pythonDir = layout.buildDirectory.dir("python").get().asFile

// Python 3.13 compilado para Android pela Chaquopy (MIT; o Python é PSF), direto do Maven Central.
val pythonZips: Configuration by configurations.creating
dependencies {
    (abis + "stdlib-pyc").forEach { pythonZips("com.chaquo.python:target:3.13.16-0:$it@zip") }
}
val preparePython by tasks.registering(Sync::class) {
    into(pythonDir)
    includeEmptyDirs = false
    duplicatesStrategy = DuplicatesStrategy.INCLUDE // os cabeçalhos vêm iguais em cada arquitetura
    // Sem SSL, módulos de teste e tabelas asiáticas: a área isolada não tem rede, e o APK fica menor.
    val skip = Regex("""(_ssl|_hashlib|_xxtestfuzz|xxlimited|xxsubtype|_codecs_|_multibytecodec|_test).*""")
    pythonZips.files.forEach { zip ->
        from(zipTree(zip)) {
            if ("stdlib" in zip.name) {
                into("assets/stdlib")
                exclude("config-*/**", "_sysconfigdata*", "_pyrepl/**", "idlelib/**", "venv/**", "ensurepip/**", "pydoc_data/**")
            } else {
                include("include/**", "jniLibs/*/libpython3.13.so", "jniLibs/*/libsqlite3_*.so", "lib-dynload/**")
                exclude { !it.isDirectory && it.path.startsWith("lib-dynload") && skip.matches(it.name) }
                // O Android só extrai bibliotecas chamadas lib*.so.
                eachFile {
                    if (path.startsWith("lib-dynload/")) {
                        val abi = relativePath.segments[1]
                        path = "jniLibs/$abi/lib_py_${name.substringBefore('.')}.so"
                    }
                }
            }
        }
    }
    // Arquivos de início do NDK, para gerar executáveis no próprio celular.
    val triples = mapOf("arm64-v8a" to "aarch64-linux-android", "x86_64" to "x86_64-linux-android")
    abis.forEach { abi ->
        from(android.sdkDirectory.resolve("ndk/$ndk/toolchains/llvm/prebuilt").walk().maxDepth(1).last()
            .resolve("sysroot/usr/lib/${triples[abi]}/26")) {
            include("crtbegin_dynamic.o", "crtend_android.o")
            into("assets/crt/$abi")
        }
    }
}
tasks.configureEach {
    if (name == "preBuild" || name.startsWith("configureCMake") || name.startsWith("generateJsonModel")) dependsOn(preparePython)
}

android {
    namespace = "dev.lzlabs.noma"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    ndkVersion = ndk

    defaultConfig {
        applicationId = "dev.lzlabs.noma"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.5.0"
        testInstrumentationRunner = "dev.lzlabs.noma.SandboxCheck"
        // -PabiX86 acrescenta x86_64, só para rodar no emulador.
        ndk { abiFilters += abis }
        // Sempre otimizado: em modo Debug a IA fica lenta demais para usar.
        externalNativeBuild { cmake { arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DANDROID_STL=c++_shared", "-DPYTHON_DIR=$pythonDir") } }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }
    // O llama.cpp procura as variantes de CPU como arquivos na pasta de bibliotecas.
    packaging { jniLibs { useLegacyPackaging = true } }
    sourceSets["main"].jniLibs.srcDir(pythonDir.resolve("jniLibs"))
    sourceSets["main"].assets.srcDir(pythonDir.resolve("assets"))
    // O Python lê a biblioteca padrão direto do APK, antes de saber descomprimir.
    // O padrão também descarta pastas começadas por "_", como zipfile/_path.
    androidResources {
        noCompress += "pyc"
        ignoreAssetsPattern = "!.git"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}

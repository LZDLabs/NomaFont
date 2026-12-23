// Configuração do TCC para rodar embutido, sem arquivos de instalação.
#pragma once
#define TCC_VERSION "0.9.28rc"
#define CONFIG_TCC_PREDEFS 1
#define CONFIG_TCC_BACKTRACE 0
#define CONFIG_TCC_BCHECK 0
#define CONFIG_TCC_SEMLOCK 0
#define CONFIG_TCC_PIE 1
#define CONFIG_TCCDIR "."
#define TCC_LIBTCC1 ""
#define CONFIG_TCC_CRTPREFIX "{B}"
#define CONFIG_TCC_SYSINCLUDEPATHS "{B}"
#define CONFIG_TCC_LIBPATHS "/system/lib64"
#define CONFIG_TCC_ELFINTERP "/system/bin/linker64"
#ifdef __ANDROID__
#define TARGETOS_ANDROID 1
#endif

// TCC com uma função a mais (LGPL 2.1, como o próprio TCC).
#include "libtcc.c"

// Liga os símbolos que faltam às funções já carregadas no processo (libc e libm), sem procurar arquivos .so no disco.
LIBTCCAPI void noma_link_process(TCCState * s) {
    const Section * syms = s->symtab;
    const int count = syms->data_offset / sizeof(ElfW(Sym));
    const char ** missing = tcc_mallocz(count * sizeof(char *));
    int n = 0;
    for (int i = 1; i < count; ++i) {
        const ElfW(Sym) * sym = (const ElfW(Sym) *) syms->data + i;
        if (sym->st_shndx == SHN_UNDEF) missing[n++] = tcc_strdup((const char *) syms->link->data + sym->st_name);
    }
    for (int i = 0; i < n; ++i) {
        void * address = dlsym(RTLD_DEFAULT, missing[i]);
        if (address) tcc_add_symbol(s, missing[i], address);
        tcc_free((void *) missing[i]);
    }
    tcc_free(missing);
}

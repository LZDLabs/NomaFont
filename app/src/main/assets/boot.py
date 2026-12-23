# Prepara o Python dentro da área isolada e executa o programa. Recebe `noma` (dict) do C++:
# code (str), files ({nome: bytes}), wheels ([bytes]), ext_dir (str).
import sys, io, builtins, importlib.machinery, importlib.util, os.path


class _Extensions:
    """Módulos em C da biblioteca padrão: o Android só extrai arquivos chamados lib*.so."""

    def find_spec(self, name, path=None, target=None):
        file = f"{noma['ext_dir']}/lib_py_{name}.so"
        if "." in name or not os.path.exists(file):
            return None
        loader = importlib.machinery.ExtensionFileLoader(name, file)
        return importlib.util.spec_from_file_location(name, file, loader=loader)


if noma["ext_dir"]:
    sys.meta_path.append(_Extensions())

import importlib.abc, zipfile, json, re, traceback

# No Android o Python manda a saída para o log do sistema; aqui ela vai para o cano do app.
sys.stdout = io.open(1, "w", buffering=1, encoding="utf-8", errors="replace", closefd=False)
sys.stderr = io.open(2, "w", buffering=1, encoding="utf-8", errors="replace", closefd=False)


class _Memory(importlib.abc.MetaPathFinder, importlib.abc.InspectLoader):
    """Importa das ferramentas salvas e dos pacotes instalados, que chegam como bytes."""

    def __init__(self, files, wheels):
        self.data = {}
        for wheel in wheels:
            with zipfile.ZipFile(io.BytesIO(wheel)) as z:
                self.data.update({n: z.read(n) for n in z.namelist() if not n.endswith("/")})
        self.data.update(files)

    def _file(self, name):
        base = name.replace(".", "/")
        for file, package in ((base + "/__init__.py", True), (base + ".py", False)):
            if file in self.data:
                return file, package
        return None, any(n.startswith(base + "/") for n in self.data)

    def find_spec(self, name, path=None, target=None):
        file, package = self._file(name)
        if file is None and not package:
            return None
        spec = importlib.machinery.ModuleSpec(name, self, origin=file, is_package=package)
        spec.has_location = file is not None
        return spec

    def exec_module(self, module):
        # Os exemplos que uma ferramenta imprime não podem se misturar à saída de quem a importa.
        if self._file(module.__name__)[0] not in noma["files"]:
            return super().exec_module(module)
        real, sys.stdout = sys.stdout, io.StringIO()
        try:
            super().exec_module(module)
        finally:
            sys.stdout = real

    def is_package(self, name):
        return self._file(name)[1]

    def get_source(self, name):
        file, _ = self._file(name)
        return importlib.util.decode_source(self.data[file]) if file else ""

    def get_data(self, path):
        try:
            return self.data[path]
        except KeyError:
            raise FileNotFoundError(path) from None

    def get_filename(self, name):
        return self._file(name)[0]

    def get_resource_reader(self, name):
        from importlib.resources.abc import TraversableResources
        buffer = io.BytesIO()
        with zipfile.ZipFile(buffer, "w") as z:
            prefix = name.replace(".", "/") + "/"
            for file in [f for f in self.data if f.startswith(prefix)]:
                z.writestr(file, self.data[file])

        class Reader(TraversableResources):
            def files(self):
                return zipfile.Path(zipfile.ZipFile(buffer), prefix)

        return Reader()


_memory = _Memory(noma["files"], noma["wheels"])
sys.meta_path.insert(0, _memory)

# Arquivos: caminhos relativos vivem na memória e voltam para o app no fim.
_real_open = builtins.open
_files = {k: bytes(v) for k, v in noma["files"].items()}
_changed = {}


class _File(io.BytesIO):
    def __init__(self, name, data, append):
        super().__init__(data)
        self._name = name
        if append:
            self.seek(0, 2)

    def flush(self):
        if not self.closed:
            _files[self._name] = _changed[self._name] = self.getvalue()

    def close(self):
        self.flush()
        super().close()


def _open(file, mode="r", buffering=-1, encoding=None, errors=None, newline=None, closefd=True, opener=None):
    if not isinstance(file, (str, os.PathLike)) or os.path.isabs(file):
        return _real_open(file, mode, buffering, encoding, errors, newline, closefd, opener)
    name = os.path.normpath(os.fspath(file))
    if name.startswith(".."):
        raise PermissionError(f"fora do ambiente do Noma: {name}")
    if "x" in mode and name in _files:
        raise FileExistsError(name)
    if "r" in mode and name not in _files:
        raise FileNotFoundError(f"[Errno 2] Arquivo não existe no ambiente: {name!r}")
    raw = io.BytesIO(_files[name]) if mode.replace("b", "").replace("t", "") == "r" else _File(
        name, b"" if "w" in mode else _files.get(name, b""), "a" in mode)
    if "b" in mode:
        return raw
    return io.TextIOWrapper(raw, encoding or "utf-8", errors, newline)


builtins.open = io.open = _open


def _input(prompt=""):
    raise EOFError("input() não funciona aqui: coloque valores de exemplo no código")


builtins.input = _input


def _run():
    code, error, status, missing = noma["code"], "", 0, ""
    # `# arquivo: nome.py` pede para guardar o próprio programa como ferramenta.
    save = re.search(r"^\s*#\s*arquivo:\s*([A-Za-z_]\w*\.py)\s*$", code, re.M)
    main = {"__name__": "__main__", "__builtins__": builtins, "__file__": "programa.py"}
    try:
        exec(compile(code, "programa.py", "exec"), main)
    except SystemExit as e:
        status = e.code if isinstance(e.code, int) else 0 if e.code is None else 1
        error = e.code if isinstance(e.code, str) else ""
    except BaseException as e:
        status = 1
        if isinstance(e, ModuleNotFoundError):
            missing = (e.name or "").split(".")[0]
        # Sem os quadros deste arquivo, que só confundiriam.
        tb = e.__traceback__.tb_next if e.__traceback__ else None
        lines = code.splitlines()
        trace = "".join(
            f"  linha {f.lineno}, em {f.name}: {lines[f.lineno - 1].strip() if 0 < f.lineno <= len(lines) else ''}\n"
            for f in traceback.extract_tb(tb) if f.filename == "programa.py")
        error = trace + "".join(traceback.format_exception_only(e)).strip()
    if save and status == 0:
        _changed[save[1]] = code.encode()
    try:
        sys.stdout.flush()
    except Exception:
        pass
    import base64
    files = {n: base64.b64encode(d).decode() for n, d in _changed.items()}
    return json.dumps({"code": status, "error": error[-2000:], "missing": missing, "files": files})


result = _run()

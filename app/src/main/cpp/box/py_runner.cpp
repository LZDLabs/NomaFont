#include "py_runner.h"

#define PY_SSIZE_T_CLEAN
#include <Python.h>

static std::string failure(const std::string & what) {
    if (PyErr_Occurred()) PyErr_Print();
    return "{\"code\":1,\"error\":\"" + what + "\",\"missing\":\"\",\"files\":{}}";
}

std::string run_python(const PythonJob & job) {
    PyPreConfig pre;
    PyPreConfig_InitIsolatedConfig(&pre);
    pre.utf8_mode = 1;
    if (PyStatus_Exception(Py_PreInitialize(&pre))) return failure("o Python não iniciou");

    PyConfig config;
    PyConfig_InitIsolatedConfig(&config);
    config.site_import = 0;
    config.write_bytecode = 0;
    config.install_signal_handlers = 0;
    config.pathconfig_warnings = 0;
    config.module_search_paths_set = 1;
    auto add_path = [&](const std::string & p) {
        wchar_t * w = Py_DecodeLocale(p.c_str(), nullptr);
        PyWideStringList_Append(&config.module_search_paths, w);
        PyMem_RawFree(w);
    };
    add_path(job.stdlib);
    if (job.ext_dir.empty()) add_path(job.stdlib + "/lib-dynload");
    PyConfig_SetString(&config, &config.program_name, L"noma");
    const PyStatus status = Py_InitializeFromConfig(&config);
    PyConfig_Clear(&config);
    if (PyStatus_Exception(status)) return failure(status.err_msg ? status.err_msg : "o Python não iniciou");

    PyObject * noma = PyDict_New();
    auto set = [&](const char * key, PyObject * value) {
        PyDict_SetItemString(noma, key, value);
        Py_XDECREF(value);
    };
    set("code", PyUnicode_DecodeUTF8(job.code.data(), job.code.size(), "replace"));
    set("ext_dir", PyUnicode_FromString(job.ext_dir.c_str()));
    PyObject * files = PyDict_New();
    for (const auto & [name, data] : job.files) {
        PyObject * bytes = PyBytes_FromStringAndSize(data.data(), data.size());
        PyDict_SetItemString(files, name.c_str(), bytes);
        Py_DECREF(bytes);
    }
    set("files", files);
    PyObject * wheels = PyList_New(0);
    for (const auto & data : job.wheels) {
        PyObject * bytes = PyBytes_FromStringAndSize(data.data(), data.size());
        PyList_Append(wheels, bytes);
        Py_DECREF(bytes);
    }
    set("wheels", wheels);

    PyObject * globals = PyDict_New();
    PyDict_SetItemString(globals, "__builtins__", PyEval_GetBuiltins());
    PyDict_SetItemString(globals, "__name__", PyUnicode_FromString("noma_boot"));
    PyDict_SetItemString(globals, "noma", noma);
    PyObject * done = PyRun_String(job.boot.c_str(), Py_file_input, globals, globals);
    if (!done) return failure("o ambiente Python falhou ao abrir");
    PyObject * result = PyDict_GetItemString(globals, "result");
    const char * text = result ? PyUnicode_AsUTF8(result) : nullptr;
    return text ? text : failure("o Python não devolveu resultado");
}

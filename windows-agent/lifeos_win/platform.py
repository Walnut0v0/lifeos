"""Minimal Windows APIs. No process killing, registry policy or browser inspection."""
import ctypes
import json
import os
from pathlib import Path
import subprocess
import tempfile


def no_console():
    """Console child tools must not create a window when launched by pythonw."""
    return {'creationflags': subprocess.CREATE_NO_WINDOW} if os.name == 'nt' else {}


def atomic(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, name = tempfile.mkstemp(dir=path.parent, prefix='.pending-')
    try:
        with os.fdopen(fd, 'w', encoding='utf8') as stream:
            json.dump(value, stream, ensure_ascii=False, separators=(',', ':'))
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(name, path)
    finally:
        if os.path.exists(name):
            os.unlink(name)


def read(path, default=None):
    path = Path(path)
    if not path.exists():
        return default
    if path.stat().st_size > 262144:
        raise ValueError('FILE_TOO_LARGE')
    return json.loads(path.read_text(encoding='utf8'))


def version(exe):
    lib = ctypes.windll.version
    size = lib.GetFileVersionInfoSizeW(str(exe), None)
    if not size:
        return 'unknown'
    buf = ctypes.create_string_buffer(size)
    lib.GetFileVersionInfoW(str(exe), 0, size, buf)
    ptr, length = ctypes.c_void_p(), ctypes.c_uint()
    if not lib.VerQueryValueW(buf, '\\', ctypes.byref(ptr), ctypes.byref(length)):
        return 'unknown'
    data = ctypes.cast(ptr, ctypes.POINTER(ctypes.c_uint32))
    a, b = data[2], data[3]
    return f'{a>>16}.{a&65535}.{b>>16}.{b&65535}'


def doctor(exe):
    exe = Path(exe)
    return {'exe_exists': exe.is_file(), 'version': version(exe) if exe.is_file() else 'unknown',
            'edition': 'manual_confirmation_required', 'tray': 'manual_confirmation_required',
            'group': 'manual_confirmation_required', 'chrome': 'manual_confirmation_required',
            'edge': 'manual_confirmation_required', 'observed': 'unknown'}


class ColdTurkeyAdapter:
    def __init__(self, exe):
        self.exe = str(Path(exe).resolve(strict=True))

    def __call__(self, command, minutes):
        if command not in ('start', 'stop') or (command == 'start' and not 1 <= minutes <= 30):
            raise ValueError('COMMAND')
        if ui_running():
            return False  # Official Windows CLI requires normal UI/tray Exit first.
        args = [self.exe, '-'+command, 'LifeOS']
        if command == 'start':
            args += ['-lock', str(minutes)]
        process = subprocess.Popen(args, shell=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, **no_console())
        try:
            return process.wait(timeout=10) == 0
        except subprocess.TimeoutExpired:
            # Do not kill the vendor's process or protection services.
            return False


def ui_running():
    result = subprocess.run(['tasklist', '/FI', 'IMAGENAME eq Cold Turkey Blocker.exe', '/FO', 'CSV', '/NH'],
                            stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=5, **no_console())
    if result.returncode != 0:
        raise RuntimeError('PROCESS_CHECK_UNKNOWN')
    return b'cold turkey blocker.exe' in result.stdout.lower()


class SingleInstance:
    def __init__(self, name='Local\\LifeOSWindowsFocusAgent'):
        self.name = name

    def __enter__(self):
        kernel = ctypes.windll.kernel32
        kernel.CreateMutexW.restype = ctypes.c_void_p
        kernel.CreateMutexW.argtypes = [ctypes.c_void_p, ctypes.c_bool, ctypes.c_wchar_p]
        self.handle = kernel.CreateMutexW(None, False, self.name)
        if not self.handle or kernel.GetLastError() == 183:
            if self.handle:
                kernel.CloseHandle(ctypes.c_void_p(self.handle))
            raise RuntimeError('ALREADY_RUNNING')
        return self

    def __exit__(self, *_):
        ctypes.windll.kernel32.CloseHandle(ctypes.c_void_p(self.handle))

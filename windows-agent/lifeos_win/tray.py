"""Own notification-area icon. Only receives clicks on its own message window."""
import ctypes as c
from ctypes import wintypes as w
import queue
import threading
import uuid


class Tray:
    def __init__(self,icon):
        self.icon=str(icon);self.events=queue.Queue();self.ready=threading.Event();self.available=False;self.hwnd=None
    def start(self):
        threading.Thread(target=self._run,daemon=True).start();self.ready.wait(3)
        return self.available
    def close(self):
        if self.hwnd:c.windll.user32.PostMessageW(c.c_void_p(self.hwnd),0x10,0,0)
    def _run(self):
        user,shell,kernel=c.windll.user32,c.windll.shell32,c.windll.kernel32
        PROC=c.WINFUNCTYPE(c.c_ssize_t,w.HWND,w.UINT,w.WPARAM,w.LPARAM)
        class WC(c.Structure):
            _fields_=[('style',w.UINT),('proc',PROC),('cls',c.c_int),('wnd',c.c_int),('instance',w.HINSTANCE),('icon',w.HICON),('cursor',w.HANDLE),('brush',w.HBRUSH),('menu',w.LPCWSTR),('name',w.LPCWSTR)]
        class GUID(c.Structure):_fields_=[('a',w.DWORD),('b',w.WORD),('d',w.WORD),('e',c.c_ubyte*8)]
        class NID(c.Structure):
            _fields_=[('size',w.DWORD),('hwnd',w.HWND),('id',w.UINT),('flags',w.UINT),('message',w.UINT),('icon',w.HICON),('tip',w.WCHAR*128),('state',w.DWORD),('mask',w.DWORD),('info',w.WCHAR*256),('timeout',w.UINT),('title',w.WCHAR*64),('infoflags',w.DWORD),('guid',GUID),('balloon',w.HICON)]
        user.DefWindowProcW.argtypes=[w.HWND,w.UINT,w.WPARAM,w.LPARAM];user.DefWindowProcW.restype=c.c_ssize_t
        user.CreateWindowExW.argtypes=[w.DWORD,w.LPCWSTR,w.LPCWSTR,w.DWORD,c.c_int,c.c_int,c.c_int,c.c_int,w.HWND,w.HMENU,w.HINSTANCE,c.c_void_p]
        user.CreateWindowExW.restype=w.HWND
        kernel.GetModuleHandleW.argtypes=[w.LPCWSTR];kernel.GetModuleHandleW.restype=w.HINSTANCE
        user.LoadImageW.argtypes=[w.HINSTANCE,w.LPCWSTR,w.UINT,c.c_int,c.c_int,w.UINT];user.LoadImageW.restype=w.HANDLE
        shell.Shell_NotifyIconW.argtypes=[w.DWORD,c.POINTER(NID)]
        data=NID();icon=None
        @PROC
        def procedure(hwnd,message,wp,lp):
            if message==0x8001 and lp in (0x202,0x203,0x205):self.events.put('show');return 0
            if message==0x10:
                shell.Shell_NotifyIconW(2,c.byref(data));user.DestroyWindow(hwnd);return 0
            if message==2:user.PostQuitMessage(0);return 0
            return user.DefWindowProcW(hwnd,message,wp,lp)
        try:
            name='LifeOS-Tray-'+uuid.uuid4().hex;instance=kernel.GetModuleHandleW(None)
            wc=WC(0,procedure,0,0,instance,None,None,None,None,name)
            if not user.RegisterClassW(c.byref(wc)):return
            self.hwnd=user.CreateWindowExW(0,name,'LifeOS',0,0,0,0,0,w.HWND(-3),None,instance,None)
            if not self.hwnd:return
            icon=user.LoadImageW(None,self.icon,1,0,0,0x10)
            data.size=c.sizeof(data);data.hwnd=self.hwnd;data.id=1;data.flags=7;data.message=0x8001;data.icon=icon;data.tip='LifeOS - focus schedule (click to open)'
            self.available=bool(shell.Shell_NotifyIconW(0,c.byref(data)))
            self.ready.set()
            msg=w.MSG()
            while user.GetMessageW(c.byref(msg),None,0,0)>0:
                user.TranslateMessage(c.byref(msg));user.DispatchMessageW(c.byref(msg))
        finally:
            self.ready.set()
            if icon:user.DestroyIcon(w.HICON(icon))

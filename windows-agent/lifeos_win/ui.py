"""Independent status interface. Closing/hiding it never stops the scheduling worker."""
from pathlib import Path
import os
import queue
import subprocess
import time
import ctypes as c
import tkinter as tk
from tkinter import ttk
from .platform import read,SingleInstance,atomic
from .icon import ensure_icon
from .tray import Tray
from .task_startup import TASK_NAME

SHOW_EVENT='Local\\LifeOSWindowsShowUI'


def show_event(create=False):
    kernel=c.windll.kernel32
    kernel.CreateEventW.argtypes=[c.c_void_p,c.c_bool,c.c_bool,c.c_wchar_p];kernel.CreateEventW.restype=c.c_void_p
    kernel.OpenEventW.argtypes=[c.c_uint32,c.c_bool,c.c_wchar_p];kernel.OpenEventW.restype=c.c_void_p
    return kernel.CreateEventW(None,False,False,SHOW_EVENT) if create else kernel.OpenEventW(2,False,SHOW_EVENT)


def worker_running():
    try:
        with SingleInstance():return False
    except RuntimeError:return True


def main():
    home=Path(os.environ['LOCALAPPDATA'])/'LifeOSWindows'
    with SingleInstance('Local\\LifeOSWindowsFocusUI'):
        root=tk.Tk();root.title('LifeOS 专注');root.geometry('440x320');root.configure(bg='#f4f8f4')
        icon=ensure_icon();root.iconbitmap(str(icon))
        tray=Tray(icon);tray.start()
        show_request=show_event(True)
        atomic(home/'ui-status.json',{'phase':'OPEN','tray_available':tray.available,'pid':os.getpid()})
        canvas=tk.Canvas(root,width=56,height=56,bg='#f4f8f4',highlightthickness=0);canvas.pack(pady=(20,4));canvas.create_oval(7,7,49,49,outline='#2a9966',width=6)
        tk.Label(root,text='LifeOS',font=('Microsoft YaHei UI',20,'bold'),bg='#f4f8f4',fg='#23543e').pack()
        status=tk.StringVar();detail=tk.StringVar()
        tk.Label(root,textvariable=status,font=('Microsoft YaHei UI',12),bg='#f4f8f4').pack(pady=10)
        tk.Label(root,textvariable=detail,font=('Microsoft YaHei UI',10),bg='#f4f8f4',wraplength=390).pack(padx=20)
        def show():
            root.deiconify();root.lift()
            atomic(home/'ui-status.json',{'phase':'OPEN','tray_available':tray.available,'pid':os.getpid()})
        def hide():
            if tray.available:root.withdraw()
            else:root.iconify()
            atomic(home/'ui-status.json',{'phase':'IN_TRAY' if tray.available else 'MINIMIZED','tray_available':tray.available,'pid':os.getpid()})
        def close_ui():
            atomic(home/'ui-status.json',{'phase':'UI_EXITED','pid':os.getpid()})
            tray.close();root.destroy()
        def update():
            if show_request and c.windll.kernel32.WaitForSingleObject(c.c_void_p(show_request),0)==0:show()
            running=worker_running()
            try:state=read(home/'state.json',{})
            except Exception:state={}
            status.set('后台调度正在运行' if running else '后台调度未运行')
            mode={'focus':'当前是专注时段','free':'当前是自由时段','invalid':'计划未就绪或已过期'}.get(state.get('desired'),'正在核对计划')
            if state.get('desired') == 'focus':
                mode = {'SLEEP': '当前是睡眠模式', 'MORNING': '当前是晨间模式'}.get(state.get('supervision_reason'), mode)
            if state.get('clock_hold'):
                mode='系统时间有变化，暂不发新指令。\n联网校时并同步日程后自动恢复。'
            elif state.get('reason')=='TAIL_GAP_UNDER_ONE_MINUTE':
                mode='本段剩余时间不足 70 秒，不再新开拦截。'
            elif state.get('command_status')=='outcome_unknown':
                mode+='，拦截指令结果未确认。\n请检查 Cold Turkey 是否已从托盘退出。'
            elif state.get('reason')=='CHANGE_RECEIVED_OLD_TIMER_REMAINS':
                mode+='，旧拦截预计 '+time.strftime('%H:%M',time.localtime(state['lock_until_estimated']))+' 到期。'
            elif state.get('pending') and state.get('command_status')=='command_accepted':
                mode+='，已发拦截指令。\n网页效果尚未核实。'
            if state.get('sync_status') == 'authorization_required':
                mode += '\nGoogle 授权已失效。重新授权后会自动同步。'
            elif state.get('sync_status') == 'sync_unavailable':
                mode += '\n暂时无法同步 Google 日程。'
            detail.set(mode+'\n关闭这个界面，后台仍会继续。'+('' if tray.available else '\n托盘暂不可用，可从桌面再次打开。'))
            try:
                while True:
                    if tray.events.get_nowait()=='show':show()
            except queue.Empty:pass
            root.after(1500,update)
        ttk.Button(root,text='收起到托盘',command=hide).pack(pady=(12,5))
        ttk.Button(root,text='退出界面（后台继续）',command=close_ui).pack()
        root.protocol('WM_DELETE_WINDOW',hide)
        update()
        try:root.mainloop()
        finally:
            tray.close()
            if show_request:c.windll.kernel32.CloseHandle(c.c_void_p(show_request))


if __name__=='__main__':
    try:main()
    except RuntimeError as error:
        if str(error)!='ALREADY_RUNNING':raise
        event=show_event()
        if event:
            c.windll.kernel32.SetEvent(c.c_void_p(event));c.windll.kernel32.CloseHandle(c.c_void_p(event))

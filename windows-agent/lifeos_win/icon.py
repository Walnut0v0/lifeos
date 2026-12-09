"""Code-generated green ring icon, no external assets or dependencies."""
from pathlib import Path
import struct
import zlib


def icon_bytes():
    size=64;rows=[]
    for y in range(size):
        row=bytearray()
        for x in range(size):
            distance=((x-31.5)**2+(y-31.5)**2)**.5
            alpha=round(255*max(0,min(1,28.5-distance,distance-20.5)))
            row.extend((42,153,102,alpha))
        rows.append(b'\0'+row)
    def chunk(kind,data):return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data)&0xffffffff)
    png=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(b''.join(rows)))+chunk(b'IEND',b'')
    return struct.pack('<HHH',0,1,1)+struct.pack('<BBBBHHII',size,size,0,0,1,32,len(png),22)+png


def ensure_icon():
    path=Path(__file__).resolve().parents[1]/'assets/green-ring.ico'
    if not path.exists():
        path.parent.mkdir(exist_ok=True);path.write_bytes(icon_bytes())
    return path


if __name__=='__main__':ensure_icon()

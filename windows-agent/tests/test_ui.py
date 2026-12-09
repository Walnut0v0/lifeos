import struct
import unittest
from lifeos_win.icon import icon_bytes


class IconTests(unittest.TestCase):
    def test_green_icon_is_a_valid_single_image_ico(self):
        data=icon_bytes()
        self.assertEqual((0,1,1),struct.unpack('<HHH',data[:6]))
        width,height,_,_,planes,bits,length,offset=struct.unpack('<BBBBHHII',data[6:22])
        self.assertEqual((64,64,1,32,22),(width,height,planes,bits,offset))
        self.assertEqual(length,len(data)-offset)
        self.assertTrue(data[offset:].startswith(b'\x89PNG\r\n\x1a\n'))

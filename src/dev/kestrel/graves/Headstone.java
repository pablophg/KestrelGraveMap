package dev.kestrel.graves;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Design C. The last pixel of the gold pointer sits over the grave's block center. */
final class Headstone {
    static final int WIDTH = 40, HEIGHT = 48;
    private static final int INK=0x141321, LIGHT=0xfff5dc, WHITE=0xf5ecd9,
        RIM=0xcdc9bf, STONE=0xb3b4be, SHADE=0x888ba3, DARK=0x555975,
        GOLD=0xffc333, HONEY=0xb36518, GLINT=0xffec8a;
    private final BufferedImage img = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);

    private void box(int x, int y, int w, int h, int color) {
        for (int j=y; j<y+h; j++)
            for (int i=x; i<x+w; i++) img.setRGB(i,j,0xff000000|color);
    }

    private void stone() {
        // Stepped shoulders and beveled rim.
        int[] widths = {7,10,12,14,16,17};
        for (int y=0;y<35;y++) {
            int w=widths[Math.min(y/2,5)];
            box(20-w,y,w*2,1,LIGHT);
            if(y>=1) {
                int a=widths[Math.min((y-1)/2,5)]-1;
                box(20-a,y,a*2,1,INK);
            }
            if(y>=3) {
                int a=widths[Math.min((y-3)/2,5)]-3;
                box(20-a,y,a*2,1,WHITE);
                box(20+a-2,y,2,1,DARK);
                box(20+a-4,y,2,1,SHADE);
            }
            if(y>=5) {
                int a=widths[Math.min((y-5)/2,5)]-5;
                box(20-a,y,a*2,1,RIM);
            }
            if(y>=7) {
                int a=widths[Math.min((y-7)/2,5)]-6;
                box(20-a,y,a*2,1,SHADE);
                if(y>=9)box(22-a,y,2*a-3,1,STONE);
            }
        }
        box(21,5,4,2,STONE); box(24,7,3,2,SHADE);
        box(6,21,2,3,RIM); box(6,30,2,4,STONE);
        box(32,26,2,3,SHADE);
        box(0,34,40,8,LIGHT); box(1,35,38,6,INK);
        box(3,36,34,4,DARK); box(3,36,32,3,STONE);
        box(3,36,3,4,WHITE); box(6,36,27,1,RIM);
        box(30,37,5,2,SHADE); box(15,38,4,1,RIM);
        // Gold inset around the 16x16 portrait.
        box(9,11,22,22,INK); box(10,12,20,20,GOLD);
        box(10,12,9,1,GLINT); box(10,13,1,9,GLINT);
        box(29,17,1,15,HONEY); box(19,31,10,1,HONEY);
        box(11,13,18,18,INK);
        // Moss on the plinth.
        box(4,33,7,3,0x40502b); box(6,31,3,4,0x617b31);
        box(8,34,7,2,0x718530); box(9,35,3,3,0x415427);
        box(7,33,3,2,0x91aa43); box(13,35,3,1,0xabb653);
        box(29,33,6,3,0x485927); box(31,31,3,4,0x7d9137);
        box(27,34,4,2,0x96a63d); box(32,32,2,2,0xb5c452);
        // Point stays legible against light terrain.
        for(int i=0;i<6;i++) {
            box(14+i,42+i,12-2*i,1,INK);
            if(i<5) {
                box(15+i,42+i,10-2*i,1,GOLD);
                box(20,42+i,5-i,1,i==0?GOLD:0xe98e12);
            }
        }
        box(15,42,5,1,GLINT);
    }

    private void skull() {
        box(15,16,10,10,WHITE); box(13,18,14,7,WHITE);
        box(16,25,8,3,WHITE); box(18,26,1,2,INK); box(21,26,1,2,INK);
        box(15,20,4,3,INK); box(21,20,4,3,INK); box(19,23,2,2,INK);
    }

    private boolean portrait(byte[] png) throws IOException {
        // Accept only small PNGs. BlueMap normally supplies a 48px layered face.
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
            var reader=ImageIO.getImageReadersByFormatName("png").next();
            try {
                reader.setInput(stream);
                int n=reader.getWidth(0);
                if(n<8 || n>512 || reader.getHeight(0)!=n) return false;
                var face=reader.read(0);
                boolean visible=false;
                for(int y=0;y<16;y++) for(int x=0;x<16;x++) {
                    int c=face.getRGB((2*x+1)*n/32,(2*y+1)*n/32);
                    if((c>>>24)>=128) {
                        box(12+x,14+y,1,1,c);
                        visible=true;
                    }
                }
                return visible;
            } finally { reader.dispose(); }
        }
    }

    static String icon(byte[] png) throws IOException {
        Headstone stone=new Headstone();
        stone.stone();
        if(png==null || !stone.portrait(png)) stone.skull();
        var bytes=new ByteArrayOutputStream();
        try(var out=new MemoryCacheImageOutputStream(bytes)) {
            if(!ImageIO.write(stone.img,"png",out)) throw new IOException("Missing PNG writer");
        }
        return "data:image/png;base64,"+Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
}

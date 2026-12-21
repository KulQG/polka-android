package ru.polkann.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Small, hand-drawn foil engravings. All coordinates are in a 100 × 130 plate. */
final class SpineArt {
    private final Canvas c;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int ink, shadow;
    private SpineArt(Canvas canvas, int inkColor, int shadowColor) {
        c = canvas; ink = inkColor; shadow = shadowColor;
        p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
    }
    static void draw(Canvas c, int motif, int ink, int shadow) {
        c.save();
        c.clipRect(0, 0, 100, 130);
        SpineArt a = new SpineArt(c, ink, shadow);
        switch ((motif % 24 + 24) % 24) {
            case 0: a.dunes(); break;
            case 1: a.moscow(); break;
            case 2: a.eye(); break;
            case 3: a.solaris(); break;
            case 4: a.manor(); break;
            case 5: a.whale(); break;
            case 6: a.hobbit(); break;
            case 7: a.prince(); break;
            case 8: a.hamlet(); break;
            case 9: a.mars(); break;
            case 10: a.ship(); break;
            case 11: a.lighthouse(); break;
            case 12: a.forest(); break;
            case 13: a.flowers(); break;
            case 14: a.feather(); break;
            case 15: a.compass(); break;
            case 16: a.night(); break;
            case 17: a.deco(); break;
            case 18: a.book(); break;
            case 19: a.butterfly(); break;
            case 20: a.hourglass(); break;
            case 21: a.olive(); break;
            case 22: a.castle(); break;
            default: a.shell(); break;
        }
        c.restore();
    }
    private void style(int color, boolean fill, float width) {
        p.setColor(color); p.setStyle(fill ? Paint.Style.FILL : Paint.Style.STROKE); p.setStrokeWidth(width);
    }
    private void path(String data, int color, boolean fill, float width) {
        // A deliberately tiny local path notation keeps each engraving legible in source.
        Path q = new Path();
        String[] t = data.split("[ ,]+"); int i = 0;
        while (i < t.length) {
            String op = t[i++];
            if (op.equals("Z")) { q.close(); continue; }
            float x = Float.parseFloat(t[i++]), y = Float.parseFloat(t[i++]);
            if (op.equals("M")) q.moveTo(x,y);
            else if (op.equals("L")) q.lineTo(x,y);
            else if (op.equals("Q")) q.quadTo(x,y,Float.parseFloat(t[i++]),Float.parseFloat(t[i++]));
            else if (op.equals("C")) q.cubicTo(x,y,Float.parseFloat(t[i++]),Float.parseFloat(t[i++]),Float.parseFloat(t[i++]),Float.parseFloat(t[i++]));
        }
        style(color,fill,width); c.drawPath(q,p);
    }
    private void f(String s) { path(s,ink,true,1); }
    private void s(String s) { path(s,ink,false,.8f); }
    private void cut(String s) { path(s,shadow,true,1); }
    private void line(float x,float y,float xx,float yy) { style(ink,false,.7f); c.drawLine(x,y,xx,yy,p); }
    private void dot(float x,float y,float r) { style(ink,true,1); c.drawCircle(x,y,r,p); }
    private void hole(float x,float y,float r) { style(shadow,true,1); c.drawCircle(x,y,r,p); }
    private void ring(float x,float y,float r) { style(ink,false,.7f); c.drawCircle(x,y,r,p); }
    private void oval(float x,float y,float xx,float yy,boolean fill) { style(ink,fill,.8f); c.drawOval(new RectF(x,y,xx,yy),p); }
    private void star(float x,float y,float r) {
        f("M "+x+" "+(y-r)+" L "+(x+r*.23f)+" "+(y-r*.23f)+" L "+(x+r)+" "+y+" L "+(x+r*.23f)+" "+(y+r*.23f)+" L "+x+" "+(y+r)+" L "+(x-r*.23f)+" "+(y+r*.23f)+" L "+(x-r)+" "+y+" L "+(x-r*.23f)+" "+(y-r*.23f)+" Z");
    }
    private void dunes() {
        dot(52,47,22);
        cut("M 0 75 Q 25 43 53 65 Q 77 84 100 71 L 100 130 L 0 130 Z");
        s("M 0 76 Q 25 45 53 65 Q 77 84 100 71");
        f("M 0 102 Q 37 102 66 80 Q 83 69 100 73 L 100 91 Q 72 91 45 111 Q 20 130 0 122 Z");
        s("M 0 94 Q 19 80 38 86 Q 49 90 60 88 M 0 120 Q 32 122 67 101 Q 84 91 100 94");
        for(int i=0;i<5;i++) line(71+i*4,107-i*2,88+i*3,102-i*2);
    }
    private void moscow() {
        dot(52,40,25);
        cut("M 0 115 L 0 104 L 11 99 L 13 87 L 15 100 L 21 102 L 25 93 L 28 101 L 36 102 L 36 80 L 42 80 L 42 61 L 47 61 L 47 51 L 50 51 L 51 24 L 52 51 L 55 51 L 55 61 L 59 61 L 59 78 L 64 78 L 64 101 L 72 101 L 76 90 L 80 100 L 88 102 L 91 92 L 94 105 L 100 107 L 100 130 L 0 130 Z");
        s("M 0 115 L 9 110 L 11 100 L 13 88 L 15 100 L 21 102 L 25 93 L 28 101 L 36 102 L 36 80 L 42 80 L 42 61 L 47 61 L 47 51 L 50 51 L 51 24 L 52 51 L 55 51 L 55 61 L 59 61 L 59 78 L 64 78 L 64 101 L 72 101 L 76 90 L 80 100 L 88 102 L 91 92 L 94 105 L 100 107");
        star(51,23,3); line(50,67,50,94); line(55,84,55,104);
        for(int i=0;i<5;i++) line(39+i*5,110,39+i*5,116);
    }
    private void eye() {
        for(int i=0;i<11;i++){float x=15+i*7, d=Math.abs(5-i); line(x,19+d*5,x,61-d*1.6f); line(x,87+d*1.6f,x,130-d*5);}
        s("M 9 75 Q 49 36 91 75 Q 51 112 9 75 Z");
        oval(30,57,70,94,false); ring(50,75,13); ring(50,75,10); dot(50,75,7);
        for(int i=0;i<24;i++){double a=i*Math.PI/12;line(50+(float)Math.cos(a)*14,75+(float)Math.sin(a)*14,50+(float)Math.cos(a)*17,75+(float)Math.sin(a)*17);}
        dot(47,71,1.7f);
    }
    private void solaris() {
        s("M -8 91 Q 27 9 105 13"); dot(80,43,9); ring(80,43,10.5f);
        f("M -5 116 Q 37 66 106 76 L 106 130 L -5 130 Z");
        for(int j=0;j<15;j++) {
            float y=80+j*3.8f;
            path("M -4 "+(y+36)+" C 23 "+(y+2)+" 62 "+(y+22)+" 72 "+y+" Q 81 "+(y-12)+" 108 "+(y-8),shadow,false,.55f);
        }
        s("M 0 115 Q 42 67 100 76");
    }
    private void manor() {
        f("M 0 112 Q 37 99 100 108 L 100 130 L 0 130 Z");
        f("M 10 110 L 10 88 L 7 88 L 16 77 L 23 84 L 23 76 L 29 76 L 29 85 L 38 77 L 49 88 L 46 88 L 46 110 Z");
        for(int y=89;y<106;y+=9) for(int x=15;x<44;x+=10) {style(shadow,true,1);c.drawRect(x,y,x+3,y+5,p);}
        cut("M 28 108 L 28 101 Q 32 97 35 101 L 35 108 Z");
        f("M 72 111 Q 82 92 79 65 L 83 64 Q 82 96 91 110 Z");
        s("M 81 86 Q 65 77 61 59 M 79 76 Q 91 64 92 45 M 80 67 Q 68 51 70 36 M 80 66 Q 81 49 77 40 M 71 60 Q 58 56 52 44 M 72 58 Q 66 46 58 43 M 88 62 L 99 56 M 91 52 L 98 43 M 68 52 L 66 37 M 61 54 L 47 50 M 77 51 L 85 39 M 77 45 L 72 30 M 79 78 L 96 72 M 66 70 L 52 62 M 63 63 L 49 59 M 90 59 L 90 36");
        s("M 0 130 Q 50 100 97 116");
    }
    private void whale() {
        f("M 40 104 Q 50 84 46 62 C 26 63 13 44 14 29 C 27 42 48 32 51 54 C 54 32 77 42 90 24 C 93 47 74 61 57 64 Q 56 86 66 104 Q 53 111 40 104 Z");
        path("M 50 59 Q 49 83 50 96 M 54 59 Q 52 80 56 95",shadow,false,.6f);
        for(int i=0;i<5;i++) {float y=101+i*6;s("M -5 "+y+" Q 13 "+(y-10)+" 29 "+y+" Q 44 "+(y+10)+" 60 "+y+" Q 79 "+(y-11)+" 105 "+y);}
    }
    private void hobbit() {
        s("M 0 60 L 22 38 L 29 44 L 49 17 L 67 43 L 77 33 L 100 58");
        f("M 24 48 L 49 17 L 42 40 L 37 38 L 29 50 L 34 36 Z M 50 18 L 67 43 L 59 38 L 57 31 L 54 33 Z M 76 34 L 90 48 L 81 43 Z");
        s("M 0 96 Q 48 64 100 96");
        ring(50,104,23); ring(50,104,19); f("M 50 80 L 52 80 L 52 126 L 50 126 Z");
        for(int x=37;x<=65;x+=7) line(x,89,x,120);
        dot(61,106,2);
        s("M 8 124 Q 21 109 15 99 M 91 124 Q 78 109 84 99");
        for(int i=0;i<4;i++){float y=120-i*7;oval(5,y-6,13,y,false);oval(16,y-10,23,y-3,true);oval(86,y-6,94,y,false);oval(76,y-10,83,y-3,true);}
    }
    private void prince() {
        star(19,31,8);star(79,16,9);star(9,74,4);dot(62,40,1);dot(91,60,1);
        f("M -3 130 C 6 80 85 68 104 130 Z");
        path("M 6 126 Q 18 98 39 98 M 76 101 L 79 98 M 85 115 L 90 116",shadow,false,.8f);
        for(int i=0;i<4;i++){style(shadow,false,.7f);c.drawOval(new RectF(15+i*20,112+(i%2)*7,22+i*20,117+(i%2)*7),p);}
        f("M 43 95 L 44 72 L 40 84 L 37 82 L 43 66 L 48 63 L 53 66 L 59 80 L 56 82 L 52 72 L 53 95 L 49 95 L 48 80 L 47 95 Z");
        dot(48,57,7);for(int i=0;i<8;i++){double a=i*Math.PI/4;dot(48+(float)Math.cos(a)*6,57+(float)Math.sin(a)*6,2);}
        f("M 52 65 Q 66 72 81 61 Q 72 78 55 69 L 74 79 Q 61 80 51 69 Z");
    }
    private void hamlet() {
        s("M 28 36 L 23 14 L 38 26 L 50 8 L 63 26 L 79 13 L 72 36 Z M 27 32 L 73 32");
        for(int x=32;x<70;x+=12){ring(x,28,2);}
        star(50,9,3);ring(23,14,2);ring(79,13,2);
        f("M 27 109 L 26 93 Q 14 86 21 67 C 24 48 68 43 79 65 Q 91 83 77 97 L 66 100 L 64 113 L 34 114 Z");
        cut("M 28 76 Q 40 69 45 80 Q 46 88 33 90 Q 25 88 28 76 Z M 53 78 Q 64 67 72 77 Q 78 88 62 91 Q 52 89 53 78 Z M 45 95 L 50 86 L 55 96 Z");
        for(int x=31;x<65;x+=5) path("M "+x+" 103 L "+(x+1)+" 114",shadow,false,1);
        s("M 20 122 L 77 118 M 31 126 L 67 125");
    }
    private void mars() {
        dot(48,46,26);
        cut("M 0 109 L 18 92 L 28 93 L 58 56 L 72 51 L 85 67 L 93 66 L 104 83 L 104 130 L 0 130 Z");
        f("M 1 109 L 18 92 L 28 93 L 58 56 L 72 51 L 55 78 L 48 81 L 31 103 Z M 73 52 L 85 67 L 80 66 L 79 82 L 75 76 L 69 91 L 67 79 Z");
        s("M 0 119 Q 20 108 37 114 L 63 103 L 83 107 L 100 100 M 0 130 Q 28 114 44 121 L 64 116 L 82 123 L 100 122 M 20 96 L 13 104 M 57 65 L 40 91");
        f("M 54 113 L 65 110 L 78 114 Z M 6 117 L 16 114 L 24 117 Z");
    }
    private void ship() {
        line(51,18,51,100);f("M 54 25 Q 62 50 82 72 L 54 72 Z M 47 35 L 20 80 L 47 76 Z M 55 78 L 83 81 L 57 89 Z");
        s("M 50 26 L 14 93 L 89 91 L 54 31 M 33 58 L 47 57");
        f("M 14 94 Q 52 104 88 92 L 75 107 L 29 108 Z");
        for(int i=0;i<3;i++){float y=113+i*6;s("M 0 "+y+" Q 17 "+(y-5)+" 34 "+y+" Q 55 "+(y+5)+" 73 "+y+" Q 87 "+(y-5)+" 100 "+y);}
        star(15,30,3);dot(82,40,1);
    }
    private void lighthouse() {
        f("M 35 110 L 43 51 L 60 51 L 68 110 Z M 40 46 L 63 46 L 63 51 L 40 51 Z M 40 34 L 52 23 L 65 34 Z");
        s("M 43 35 L 43 45 M 60 35 L 60 45 M 49 35 L 49 45 M 54 35 L 54 45 M 44 40 L 0 25 M 44 43 L 0 55 M 60 40 L 100 25 M 60 43 L 100 55");
        cut("M 41 66 L 62 58 L 64 70 L 39 78 Z M 38 92 L 66 81 L 67 93 L 36 104 Z M 48 110 L 48 98 Q 52 93 56 98 L 56 110 Z");
        f("M 2 120 L 18 107 L 26 112 L 39 105 L 77 112 L 93 107 L 102 122 Z");s("M 0 127 Q 27 120 50 127 Q 73 133 100 125");
    }
    private void pine(float x,float y,float h) { f("M "+x+" "+y+" L "+(x-h*.23f)+" "+(y+h*.5f)+" L "+(x-h*.1f)+" "+(y+h*.46f)+" L "+(x-h*.32f)+" "+(y+h*.78f)+" L "+(x-h*.12f)+" "+(y+h*.73f)+" L "+(x-h*.4f)+" "+(y+h)+" L "+(x+h*.4f)+" "+(y+h)+" L "+(x+h*.12f)+" "+(y+h*.73f)+" L "+(x+h*.32f)+" "+(y+h*.78f)+" L "+(x+h*.1f)+" "+(y+h*.46f)+" L "+(x+h*.23f)+" "+(y+h*.5f)+" Z");line(x,y+h,x,y+h+9); }
    private void forest() {ring(75,30,15);pine(17,55,47);pine(80,66,38);pine(48,25,82);path("M 48 51 L 48 107 M 48 68 L 36 78 M 48 83 L 63 94",shadow,false,.7f);s("M 0 121 Q 34 110 100 121 M 22 127 Q 51 122 78 126");}
    private void flowers() {s("M 49 124 Q 38 82 29 49 M 51 123 Q 68 75 77 42 M 51 124 L 52 66");for(int j=0;j<3;j++){float x=j==0?29:j==1?77:52,y=j==0?43:j==1?36:62;for(int i=0;i<7;i++){double a=i*Math.PI*2/7;oval(x+(float)Math.cos(a)*7-3,y+(float)Math.sin(a)*7-5,x+(float)Math.cos(a)*7+3,y+(float)Math.sin(a)*7+5,false);}dot(x,y,3);}f("M 44 101 Q 19 101 19 81 Q 40 81 44 101 Z M 59 94 Q 84 91 85 72 Q 65 74 59 94 Z M 49 114 Q 24 120 27 101 Q 43 100 49 114 Z");}
    private void feather() {f("M 29 108 Q 14 64 66 20 Q 91 56 47 96 L 29 108 Z");path("M 29 107 Q 44 73 67 27 M 38 88 L 25 80 M 44 76 L 30 67 M 50 65 L 38 55 M 55 54 L 46 44 M 37 91 L 61 84 M 44 78 L 73 66 M 51 64 L 77 51 M 58 51 L 75 37",shadow,false,.8f);s("M 18 126 Q 42 76 67 27");}
    private void compass() {ring(50,70,36);ring(50,70,31);ring(50,70,4);for(int i=0;i<32;i++){double a=i*Math.PI/16;line(50+(float)Math.cos(a)*33,70+(float)Math.sin(a)*33,50+(float)Math.cos(a)*36,70+(float)Math.sin(a)*36);}f("M 50 22 L 58 63 L 50 70 L 42 77 Z M 50 118 L 42 77 L 50 70 L 58 63 Z M 4 70 L 43 62 L 50 70 L 57 78 Z M 96 70 L 57 78 L 50 70 L 43 62 Z");s("M 50 22 L 50 70 L 96 70 M 50 118 L 50 70 L 4 70");star(50,12,3);}
    private void night() {dot(56,59,27);hole(67,49,26);star(17,30,6);star(80,94,5);star(28,101,8);dot(87,25,1.3f);dot(15,72,1);dot(59,115,1);s("M 6 120 Q 43 105 96 122");}
    private void deco() {for(int i=0;i<5;i++)s("M "+(8+i*8)+" 119 L "+(8+i*8)+" "+(64-i*10)+" L 50 "+(16+i*10)+" L "+(92-i*8)+" "+(64-i*10)+" L "+(92-i*8)+" 119");ring(50,91,16);star(50,91,11);line(9,124,91,124);}
    private void book() {s("M 50 114 L 50 43 Q 29 25 9 36 L 9 103 Q 29 94 50 114 Q 71 94 91 103 L 91 36 Q 71 25 50 43 M 5 41 L 5 109 Q 27 101 50 119 Q 73 101 95 109 L 95 41");for(int i=0;i<7;i++){float y=48+i*7;s("M 17 "+y+" Q 31 "+(y-5)+" 43 "+(y+3)+" M 57 "+(y+3)+" Q 70 "+(y-5)+" 83 "+y);}star(50,17,7);}
    private void butterfly() {f("M 48 65 C 18 5 0 43 24 71 C 1 93 30 119 48 78 Z M 52 65 C 82 5 100 43 76 71 C 99 93 70 119 52 78 Z");path("M 45 62 Q 22 33 20 50 Q 21 65 42 70 M 43 78 Q 21 82 29 97 Q 38 96 43 78 M 55 62 Q 78 33 80 50 Q 79 65 58 70 M 57 78 Q 79 82 71 97 Q 62 96 57 78",shadow,false,1);oval(47,55,53,90,true);s("M 49 57 Q 39 38 36 44 M 51 57 Q 61 38 64 44");}
    private void hourglass() {s("M 27 29 C 27 56 39 55 48 70 C 36 85 27 85 27 113 L 73 113 C 73 85 64 85 52 70 C 61 55 73 56 73 29 Z");f("M 21 22 L 79 22 L 79 28 L 21 28 Z M 21 115 L 79 115 L 79 121 L 21 121 Z M 35 45 L 65 45 Q 62 56 50 65 Q 38 56 35 45 Z M 31 110 Q 50 86 69 110 Z");line(50,68,50,91);star(13,64,4);star(87,88,4);}
    private void olive() {s("M 22 124 Q 66 93 72 25");for(int i=0;i<6;i++){float x=34+i*6,y=109-i*14;f("M "+x+" "+y+" Q "+(x-24)+" "+(y-5)+" "+(x-18)+" "+(y-22)+" Q "+x+" "+(y-16)+" "+x+" "+y+" Z M "+x+" "+y+" Q "+(x+24)+" "+(y-2)+" "+(x+24)+" "+(y-19)+" Q "+(x+7)+" "+(y-18)+" "+x+" "+y+" Z");} }
    private void castle() {f("M 13 119 L 13 64 L 9 64 L 20 43 L 32 64 L 28 64 L 28 86 L 39 86 L 39 44 L 35 44 L 50 19 L 65 44 L 61 44 L 61 86 L 72 86 L 72 64 L 68 64 L 80 43 L 91 64 L 87 64 L 87 119 Z");cut("M 43 119 L 43 101 Q 50 90 57 101 L 57 119 Z");for(int x=18;x<87;x+=16){style(shadow,true,1);c.drawRect(x,73,x+3,81,p);}hole(50,58,4);s("M 0 126 Q 50 116 100 126");}
    private void shell() {s("M 49 117 C 38 112 4 81 9 58 C 14 40 27 47 31 37 C 39 20 48 31 51 29 C 68 19 69 38 78 39 C 97 39 97 61 88 81 L 58 117 Z");for(int i=0;i<9;i++){float x=13+i*9;s("M 51 115 Q "+x+" 82 "+x+" "+(i<3?55-i*5:i>5?38+(i-5)*7:34));}f("M 40 120 L 61 120 L 64 125 L 36 125 Z");}
}

package ru.polkann.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Native, resolution-independent cloth bindings. All dimensions below are design units. */
public final class SpineRenderer {
    private SpineRenderer() {}
    private static final int[] CLOTH = {
        0xffaa4f26,0xff622b48,0xff292e37,0xff203d2d,0xffe9dab9,0xff20375d,
        0xff203c2c,0xffe9d8b7,0xff302747,0xffa5412b,0xff254454,0xff3f5160,
        0xff304735,0xff783d4c,0xff49394c,0xff704a30,0xff25354c,0xff39514c,
        0xff5d3448,0xff355354,0xff283c5a,0xff5e493d,0xff6a382e,0xff453c58
    };
    private static String normalized(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replace('ё','е').replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll(" +", " ");
    }
    private static int seed(String title, String author) {
        String s = normalized(title) + "|" + normalized(author);
        int h = 0x811c9dc5;
        for (int i=0;i<s.length();i++) { h ^= s.charAt(i); h *= 0x01000193; }
        return h;
    }
    public static float heightFactor(String title, String author) {
        return .90f + ((seed(title,author) >>> 8) & 1023) / 10230f;
    }
    private static int reference(String title) {
        String s=normalized(title);
        String[] known={"дюна","мастер и маргарита","1984","солярис","джейн эйр","моби дик","хоббит","маленький принц","гамлет","марсианин"};
        String[] english={"dune","master and margarita","1984","solaris","jane eyre","moby dick","hobbit","little prince","hamlet","martian"};
        for(int i=0;i<known.length;i++) if(s.contains(known[i]) || s.contains(english[i])) return i;
        return -1;
    }
    private static int motif(String title, String author) {
        int reference=reference(title);
        if(reference>=0)return reference;
        String s=normalized(title);
        String[] classics={"преступление и наказание","анна каренина","вишневый сад","война и мир","гордость и предубеждение","франкенштейн","дракула","алиса в стране чудес","о дивный новый мир","451 по фаренгейту","автостопом по галактике"};
        int[] classicMotifs={14,13,12,15,17,22,16,19,18,20,3};
        for(int i=0;i<classics.length;i++) if(s.contains(classics[i])) return classicMotifs[i];
        String[][] keys={{"море","парус","кораб","sea","sail"},{"маяк","lighthouse"},{"лес","дерев","forest"},{"цвет","сад","flower","garden"},{"поэз","стих","перо","poem"},{"путеш","света","компас","travel"},{"звезд","ночь","лун","star","moon"},{"велик","гэтсби","gatsby","deco"},{"книга","книж","book"},{"бабоч","butterfly"},{"время","час","time"},{"олив","olive"},{"замок","собор","castle"},{"раковин","shell"}};
        for(int i=0;i<keys.length;i++) for(String key:keys[i]) if(s.contains(key)) return i+10;
        // Unknown genres receive quiet bookplate emblems, never another classic's scene.
        int[] neutralMotifs={14,21,17,23,20,16,15,18,19};
        return neutralMotifs[(seed(title,author)>>>4)%neutralMotifs.length];
    }
    static int clothColor(String title, String author) {
        return CLOTH[palette(reference(title), seed(title, author))];
    }

    private static int palette(int reference, int seed) {
        return reference >= 0 ? reference : (seed >>> 16) % CLOTH.length;
    }
    private static int mix(int a,int b,float f) {
        return Color.rgb((int)(Color.red(a)*(1-f)+Color.red(b)*f),(int)(Color.green(a)*(1-f)+Color.green(b)*f),(int)(Color.blue(a)*(1-f)+Color.blue(b)*f));
    }
    public static void draw(Canvas canvas, RectF bounds, String title, String author) {
        draw(canvas, bounds, title, author, true);
    }

    static void draw(Canvas canvas, RectF bounds, String title, String author, boolean showTitle) {
        if(bounds.width()<=0 || bounds.height()<=0) return;
        int save=canvas.save();
        canvas.translate(bounds.left,bounds.top);
        canvas.scale(bounds.width()/100f,bounds.height()/385f);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        int m=motif(title,author), reference=reference(title);
        // Palette uses separate hash bits; books sharing an emblem retain individuality.
        int seed = seed(title, author);
        int palette = palette(reference, seed);
        int base=CLOTH[palette];
        boolean ivory=palette==4 || palette==7;
        int foil=ivory?0xff785c31:0xffe9c879;
        int ink=ivory?0xff393226:0xfff1dba0;
        int shadow=ivory?0xffaa8e59:mix(base,Color.BLACK,.36f);
        Path book=new Path();
        book.moveTo(4,3); book.cubicTo(22,-.3f,79,-.3f,96,3);
        book.quadTo(100,4,100,8); book.lineTo(100,380);
        book.quadTo(100,384,96,384); book.quadTo(50,386,4,384);
        book.quadTo(0,384,0,380); book.lineTo(0,8); book.quadTo(0,4,4,3); book.close();
        canvas.clipPath(book);
        p.setShader(new LinearGradient(0,0,100,0,new int[]{mix(base,Color.BLACK,.32f),mix(base,Color.WHITE,.10f),base,mix(base,Color.BLACK,.04f),mix(base,Color.BLACK,.34f)},new float[]{0,.10f,.40f,.78f,1},Shader.TileMode.CLAMP));
        canvas.drawPath(book,p); p.setShader(null);
        // A broad soft sheen models a rounded spine without a texture bitmap.
        p.setShader(new LinearGradient(0,0,0,385,new int[]{0x18ffffff,0x00ffffff,0x00000000,0x12000000},new float[]{0,.15f,.84f,1},Shader.TileMode.CLAMP));
        canvas.drawPath(book,p); p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(.65f); p.setColor(mix(base,Color.BLACK,.45f)); canvas.drawPath(book,p);
        p.setColor(foil); p.setStrokeWidth(1.7f);
        canvas.drawLine(5,15,95,15,p); canvas.drawLine(5,369,95,369,p);
        p.setStrokeWidth(.65f); canvas.drawLine(5,21,95,21,p); canvas.drawLine(5,375,95,375,p);
        int ornament=(seed>>>2)&3;
        Path arch=new Path(); arch.moveTo(5,42); arch.cubicTo(19,12,81,12,95,42);
        if(ornament!=2) canvas.drawPath(arch,p);
        if(ornament==1 || ornament==3) {canvas.drawLine(5,21,5,39,p);canvas.drawLine(95,21,95,39,p);}
        if(ornament==2) {
            canvas.drawLine(8,28,40,28,p);canvas.drawLine(60,28,92,28,p);
            Path d=new Path(); d.moveTo(50,23);d.lineTo(54,28);d.lineTo(50,33);d.lineTo(46,28);d.close();canvas.drawPath(d,p);
        }
        p.setStyle(Paint.Style.FILL);
        if (showTitle) drawTitle(canvas,p,title==null || title.trim().isEmpty()?"Без названия":title.trim(),ink);
        int artSave=canvas.save(); canvas.translate(3,showTitle ? 240 : 145); canvas.scale(.94f,.94f);
        SpineArt.draw(canvas,m,foil,shadow); canvas.restoreToCount(artSave);
        canvas.restoreToCount(save);
    }
    private static List<String> wrap(String text,Paint p,float width) {
        List<String> lines=new ArrayList<>(); String line="";
        for(String word:text.replaceAll("\\s+"," ").split(" ")) {
            if(line.isEmpty()) line=word;
            else if(p.measureText(line+" "+word)<=width) line+=" "+word;
            else {lines.add(line);line=word;}
        }
        if(!line.isEmpty())lines.add(line); return lines;
    }
    private static String ellipsize(String text,Paint p,float width,boolean force) {
        if(!force && p.measureText(text)<=width)return text;
        String end="…";
        while(!text.isEmpty() && p.measureText(text+end)>width) {
            int cut=text.lastIndexOf(' ');
            if(cut>0) text=text.substring(0,cut);
            else text=text.substring(0,text.offsetByCodePoints(text.length(),-1));
        }
        return text+end;
    }
    private static void drawTitle(Canvas canvas, Paint p,String title,int ink) {
        p.setTypeface(Typeface.create("serif",Typeface.NORMAL)); p.setColor(ink);p.setTextAlign(Paint.Align.CENTER);
        List<String> lines=null; float size=39;
        // Rotation leaves 187 units along the spine and 83 across it.
        for(;size>=18;size-=.5f) {
            p.setTextSize(size);lines=wrap(title,p,187);
            Paint.FontMetrics fm=p.getFontMetrics();
            boolean wordsFit=true;
            for(String line:lines)if(p.measureText(line)>187){wordsFit=false;break;}
            if(wordsFit && lines.size()<=3 && (fm.descent-fm.ascent)*lines.size()<=83) break;
        }
        if(lines==null)return;
        // Keep the spine readable; the book detail view owns the complete title.
        if(size<18) {
            p.setTextSize(18);lines=wrap(title,p,187);
            boolean omitted=lines.size()>3;
            while(lines.size()>3)lines.remove(lines.size()-1);
            for(int i=0;i<lines.size();i++) lines.set(i,ellipsize(lines.get(i),p,187,omitted && i==lines.size()-1));
        }
        int save=canvas.save();canvas.translate(50,141);canvas.rotate(-90);
        Paint.FontMetrics fm=p.getFontMetrics();float leading=fm.descent-fm.ascent;
        float baseline=-(lines.size()-1)*leading/2f-(fm.ascent+fm.descent)/2f;
        for(String line:lines){canvas.drawText(line,0,baseline,p);baseline+=leading;}
        canvas.restoreToCount(save);
    }
}

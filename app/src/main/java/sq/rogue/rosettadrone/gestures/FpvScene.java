package sq.rogue.rosettadrone.gestures;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.Random;
import static sq.rogue.rosettadrone.gestures.FpvCourse.*;

/** Perspective-rendered low-poly playground; camera follows only the local simulation model. */
final class FpvScene extends View {
    private static final int SKY=0xff46a4d5, HAZE=0xffc7e4e6, GRASS=0xff7cad6c;
    private static final int ROAD=0xff536879, PATH=0xffbdc8be, INK=0xff102936, TEAL=0xff65f5d6;
    private static final double NEAR=.12, PITCH=Math.toRadians(9), CP=Math.cos(PITCH), SP=Math.sin(PITCH);
    private static final int[] WALL={0xffecd4ab,0xffdb9e82,0xffebdfbf,0xffbbd0bf,0xffe6c6b5,0xffcee0d5};
    private static final int[] ROOF={0xffab5a49,0xff536b78,0xffa45f55,0xff53636b,0xff906457};
    private static final int[] CAR={0xffee8e57,0xff44b9b1,0xffefe3b5,0xff48719f,0xffd66b66,0xffdddde5};
    private static final int[] TREE={0xff3d8272,0xff4a956a,0xff5e9d64,0xff70a267};
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final ArrayList<Face> floor=new ArrayList<>(), objects=new ArrayList<>(), visible=new ArrayList<>();
    private final Face[][] gates=new Face[GATES.length][];
    private static final Comparator<Face> FAR_FIRST=(a,b)->Double.compare(b.depth,a.depth);
    private final double[] ax=new double[10], ay=new double[10], az=new double[10];
    private final double[] bx=new double[10], by=new double[10], bz=new double[10];
    private Pt eye=ORIGIN;
    private double cos=1,sin,focal,cx,cy,heading;
    private int gate,bumps;
    private long elapsed;
    private boolean running,motors,complete;
    private String status="";
    private final float d;
    private static final class Face {
        final Pt[] points;
        final double x,y,z,r;
        final int color;
        double depth;
        int tint;
        Face(int color,Pt... q) {
            this.color=tint=color;points=q;
            double x=0,y=0,z=0,r=0;
            for(Pt v:q){x+=v.x;y+=v.y;z+=v.z;}
            this.x=x/q.length;this.y=y/q.length;this.z=z/q.length;
            for(Pt v:q)r=Math.max(r,Math.sqrt(Math.pow(v.x-this.x,2)+Math.pow(v.y-this.y,2)+Math.pow(v.z-this.z,2)));
            this.r=r;
        }
    }

    FpvScene(Context c) {
        super(c);d=getResources().getDisplayMetrics().density;
        setContentDescription("Simulated drone camera, FPV course");
        buildWorld();
    }
    void show(GesturePreviewModel model,Run run,long now,String status) {
        double h=Math.toRadians(model.heading());cos=Math.cos(h);sin=Math.sin(h);heading=model.heading();
        eye=new Pt(model.eastCm()*SCALE,model.altitudeCm()*SCALE+.40,model.northCm()*SCALE);
        gate=run.next;bumps=run.bumps;elapsed=run.elapsed(now);running=run.startedAt!=0;
        motors=model.started();complete=run.finishedAt!=0;this.status=status;
        invalidate();
    }
    private static Pt pt(double x,double y,double z) { return new Pt(x,y,z); }
    private void face(int color,Pt... q) {objects.add(new Face(color,q));}
    private void ground(int color,double x0,double z0,double x1,double z1) {
        floor.add(new Face(color,pt(x0,0,z0),pt(x0,0,z1),pt(x1,0,z1),pt(x1,0,z0)));
    }
    private static int mix(int a,int b,double t) {
        t=Math.max(0,Math.min(1,t));
        return Color.rgb((int)(Color.red(a)+(Color.red(b)-Color.red(a))*t),
                (int)(Color.green(a)+(Color.green(b)-Color.green(a))*t),
                (int)(Color.blue(a)+(Color.blue(b)-Color.blue(a))*t));
    }
    private void buildWorld() {
        Random rng=new Random(87);
        for(int x=-72;x<72;x+=8)for(int z=-72;z<72;z+=8)
            ground(mix(GRASS,0xff527e60,rng.nextDouble()*.22),x,z,x+8,z+8);
        ground(PATH,-3.9,-12,3.9,22.2);ground(PATH,-18,13.3,36,21.5);
        ground(PATH,17.4,19.5,24.6,38.2);
        ground(ROAD,-2.9,-12,2.9,21.4);ground(ROAD,-18,14.4,36,20.4);
        ground(0xff88928c,18.3,20,23.7,37.2);
        for(int n=-11;n<13;n+=3)ground(0xffefd694,-.048,n,.048,n+1.35);
        for(int e=-17;e<36;e+=3)ground(0xffefd694,e,17.35,e+1.25,17.45);
        crossings();
        for(int n=0;n<18;n++) ground(n%2==0?0xffa8bb87:0xff9aaf7e,15+n*.8,38,15.38+n*.8,42);
        for(int i=0;i<HOUSES.length;i++) house(HOUSES[i],i);
        for(int i=0;i<TREES.length;i++) tree(TREES[i][0],TREES[i][1],i);
        for(int i=0;i<CARS.length;i++) car(CARS[i],CAR[i%CAR.length]);
        for(double[] pole:new double[][]{{3.4,4},{-3.4,8},{3.4,12},{-3.6,17},{8,14},{14,21},{21,14},{29,21},{24,24},{18,31}})lamp(pole[0],pole[1]);
        for(int i=0;i<gates.length;i++) gates[i]=gateFaces(GATES[i]);
    }
    private void crossings() {
        for(int i=0;i<8;i++) {
            double x=-2.56+i*.69;ground(0xffe2e8dd,x,13.1,x+.35,14.03);
            ground(0xffe2e8dd,x+21,21.0,x+21.35,21.94);
        }
        for(int i=0;i<6;i++)ground(0xffe2e8dd,4.1,14.8+i*.87,5.08,15.22+i*.87);
        ground(0xff3f676a,-1.85,-1.45,1.85,1.45);
        ground(0xff79d3c3,-1.66,-1.26,1.66,1.26);
        ground(0xff284954,-1.57,-1.16,1.57,1.16);
        for(double x:new double[]{-.49,.26})ground(0xffb3eff0,x,-.72,x+.23,.72);
        ground(0xffb3eff0,-.49,-.13,.49,.10);
    }
    private Pt rotated(double cx,double cz,double x,double y,double z,double s,double c) {
        return pt(cx+x*c+z*s,y,cz-x*s+z*c);
    }
    private void box(double cx,double cz,double x0,double y0,double z0,double x1,double y1,double z1,double s,double c,int tint) {
        Pt a=rotated(cx,cz,x0,y0,z0,s,c), b=rotated(cx,cz,x1,y0,z0,s,c), c0=rotated(cx,cz,x1,y0,z1,s,c), d0=rotated(cx,cz,x0,y0,z1,s,c);
        Pt e=rotated(cx,cz,x0,y1,z0,s,c), f=rotated(cx,cz,x1,y1,z0,s,c), g=rotated(cx,cz,x1,y1,z1,s,c), h=rotated(cx,cz,x0,y1,z1,s,c);
        face(tint,a,e,f,b);face(mix(tint,INK,.17),b,f,g,c0);face(mix(tint,INK,.25),c0,g,h,d0);face(mix(tint,INK,.07),d0,h,e,a);
        face(mix(tint,Color.WHITE,.2),e,h,g,f);
    }
    private void house(float[] q,int i) {
        double x=q[0],z=q[2],w=q[3]*.5,y=q[4],l=q[5]*.5,roof=1.35+(i%3)*.17;
        int wall=WALL[i%WALL.length],tile=ROOF[i%ROOF.length];
        ground(0xffa7b3a5,x-w-.27,z-l-.27,x+w+.27,z+l+.27);
        box(x,z,-w,0,-l,w,y,l,0,1,wall);
        Pt a=pt(x-w-.15,y,z-l-.18),b=pt(x+w+.15,y,z-l-.18),c=pt(x+w+.15,y,z+l+.18),e=pt(x-w-.15,y,z+l+.18);
        Pt r0=pt(x,y+roof,z-l-.18),r1=pt(x,y+roof,z+l+.18);
        face(tile,a,r0,r1,e);face(mix(tile,INK,.23),r0,b,c,r1);
        face(wall,a,b,r0);face(mix(wall,INK,.2),e,r1,c);
        int levels=y>6.1?3:2;
        for(int f=0;f<levels;f++)for(int k=-1;k<=1;k++) {
            double h=1.05+f*1.52,xx=x+k*w*.63;
            window(xx,h,z-l-.014,.68,.81,true);window(xx,h,z+l+.014,.68,.81,true);
            double zz=z+k*l*.64;
            window(x-w-.014,h,zz,.71,.83,false);window(x+w+.014,h,zz,.71,.83,false);
        }
        double doorZ=z-l-.016;
        face(0xff54616a,pt(x-.45,0,doorZ),pt(x-.45,1.6,doorZ),pt(x+.45,1.6,doorZ),pt(x+.45,0,doorZ));
        if(i%3==0)box(x+.8,z+.5,-.21,y+.6,-.22,.21,y+roof+.29,.22,0,1,0xff826e64);
    }
    private void window(double x,double y,double z,double w,double h,boolean alongX) {
        surface(x,y,z,w+.14,h+.12,alongX,0xffebe7df);
        surface(x,y+.045,z,w,h,alongX,0xff477484);
        surface(x,y+h*.54,z,w,.049,alongX,0xffb6dadd);
    }
    private void surface(double x,double y,double z,double w,double h,boolean alongX,int color) {
        double dx=alongX?w*.5:0,dz=alongX?0:w*.5;
        face(color,pt(x-dx,y,z-dz),pt(x-dx,y+h,z-dz),pt(x+dx,y+h,z+dz),pt(x+dx,y,z+dz));
    }
    private void tree(double x,double z,int i) {
        double y=1.20;
        int leaf=TREE[i%TREE.length];
        box(x,z,-.11,0,-.11,.11,1.87,.11,0,1,0xff795c46);
        for(int k=0;k<6;k++) {
            double a=k*Math.PI/3,b=(k+1)*Math.PI/3;
            Pt a0=pt(x+.47*Math.cos(a),y,z+.47*Math.sin(a)),b0=pt(x+.47*Math.cos(b),y,z+.47*Math.sin(b));
            Pt a1=pt(x+.98*Math.cos(a),2.16,z+.98*Math.sin(a)),b1=pt(x+.98*Math.cos(b),2.16,z+.98*Math.sin(b));
            face(mix(leaf,INK,.09+k*.022),a0,a1,b1,b0);
            face(mix(leaf,0xffa4d267,.20+k*.052),a1,pt(x+.12,3.61,z-.10),b1);
        }
    }
    private void car(float[] q,int tint) {
        double x=q[0],z=q[1],s=q[2]==90?1:0,c=q[2]==0?1:0;
        box(x,z,-.67,.16,-1.43,.67,.67,1.43,s,c,tint);
        box(x,z,-.51,.64,-.75,.51,1.02,.52,s,c,0xff547681);
        box(x,z,-.49,1.00,-.66,.49,1.05,.44,s,c,tint);
        for(double w:new double[]{-.62,.62}) for(double t:new double[]{-.96,.88})
            box(x,z,w-.12,.04,t-.24,w+.12,.43,t+.24,s,c,0xff293844);
        for(double w:new double[]{-.41,.41}) {
            box(x,z,w-.13,.42,1.421,w+.13,.59,1.47,s,c,0xffffedb7);
            box(x,z,w-.13,.42,-1.46,w+.13,.59,-1.42,s,c,0xffcf4e4f);
        }
    }
    private void lamp(double x,double z) {
        box(x,z,-.044,0,-.044,.044,3.0,.044,0,1,0xff4c686e);
        box(x,z,-.065,2.96,-.065,.51,3.04,.065,0,1,0xff4c686e);
        box(x,z,.29,2.87,-.104,.55,2.99,.104,0,1,0xffeff2d3);
    }
    private Face[] gateFaces(Gate g) {
        ArrayList<Face> q=new ArrayList<>();
        double t=.15,w=g.halfW,h=g.halfH;
        for(double depth:new double[]{-.09,.09}) {
            q.add(new Face(0,g.point(-w-t,-h-t,depth),g.point(-w,-h-t,depth),g.point(-w,h+t,depth),g.point(-w-t,h+t,depth)));
            q.add(new Face(0,g.point(w,-h-t,depth),g.point(w+t,-h-t,depth),g.point(w+t,h+t,depth),g.point(w,h+t,depth)));
            q.add(new Face(0,g.point(-w,h,depth),g.point(w,h,depth),g.point(w,h+t,depth),g.point(-w,h+t,depth)));
            q.add(new Face(0,g.point(-w,-h-t,depth),g.point(w,-h-t,depth),g.point(w,-h,depth),g.point(-w,-h,depth)));
        }
        return q.toArray(new Face[0]);
    }
    private double depth(double x,double y,double z) {return ((x-eye.x)*sin+(z-eye.z)*cos)*CP-(y-eye.y)*SP;}
    private boolean inView(Face f) {
        double right=(f.x-eye.x)*cos-(f.z-eye.z)*sin;
        return f.depth+f.r>=NEAR && f.depth-f.r<100 && Math.abs(right)<Math.max(0,f.depth)*1.25+f.r*2;
    }
    private void project(Canvas c,Face f,boolean fog) {
        int n=f.points.length;
        for(int i=0;i<n;i++) {
            Pt q=f.points[i]; double dy=q.y-eye.y,dz=(q.x-eye.x)*sin+(q.z-eye.z)*cos;
            ax[i]=(q.x-eye.x)*cos-(q.z-eye.z)*sin;
            ay[i]=dy*CP+dz*SP;az[i]=dz*CP-dy*SP;
        }
        int out=0;
        for(int b=0,a=n-1;b<n;a=b++) {
            boolean ain=az[a]>=NEAR,bin=az[b]>=NEAR;
            if(ain!=bin) {
                double t=(NEAR-az[a])/(az[b]-az[a]);
                bx[out]=ax[a]+t*(ax[b]-ax[a]);by[out]=ay[a]+t*(ay[b]-ay[a]);bz[out++]=NEAR;
            }
            if(bin){bx[out]=ax[b];by[out]=ay[b];bz[out++]=az[b];}
        }
        if(out<3)return;
        path.rewind();
        for(int i=0;i<out;i++) {
            float sx=(float)(cx+bx[i]*focal/bz[i]),sy=(float)(cy-by[i]*focal/bz[i]);
            if(i==0)path.moveTo(sx,sy);else path.lineTo(sx,sy);
        }
        path.close();p.setColor(fog ? mix(f.tint,HAZE,(f.depth-23)/92):f.tint);c.drawPath(path,p);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w=getWidth(),h=getHeight(); if(w<=0||h<=0)return;
        focal=w*.72;cx=w*.5;cy=h*.50;
        float horizon=(float)(cy-focal*SP/CP);
        p.setShader(new LinearGradient(0,0,0,Math.max(5,horizon+20*d),SKY,HAZE,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);p.setShader(null);
        p.setColor(0xffe6efdf); c.drawCircle(w*.79f,Math.max(23*d,horizon*.29f),12*d,p);
        hills(c,w,horizon);
        p.setColor(GRASS);c.drawRect(0,horizon+1,w,h,p);
        for(Face f:floor){f.depth=depth(f.x,f.y,f.z);if(inView(f))project(c,f,true);}
        visible.clear();
        for(Face f:objects){f.depth=depth(f.x,f.y,f.z);if(inView(f))visible.add(f);}
        for(int i=0;i<gates.length;i++)for(Face f:gates[i]) {
            f.depth=depth(f.x,f.y,f.z);
            if(!inView(f))continue;
            f.tint=i==gate ? 0xfffadc77 : i<gate ? 0xff4fbaab : 0xff7abac7;
            visible.add(f);
        }
        visible.sort(FAR_FIRST);
        for(Face f:visible) project(c,f,true);
        hud(c,w,h);
    }
    private void hills(Canvas c,float w,float y) {
        for(int row=0;row<2;row++) {
            p.setColor(row==0?0xffabcac4:0xff87b4a1);
            path.rewind();path.moveTo(0,y+1);
            for(int i=0;i<=40;i++) {
                double at=i/40.0, phase=heading*.029+at*7.7;
                double wave=Math.sin(phase*1.6+row)*.42+Math.sin(phase*2.9+row*4)*.26;
                path.lineTo((float)(w*at),(float)(y-d*((row==0?14:7)+wave*(row==0?21:10))));
            }
            path.lineTo(w,y+1);path.close();c.drawPath(path,p);
        }
    }
    private void hud(Canvas c,float w,float h) {
        float pad=10*d;
        p.setColor(0xc8102936);c.drawRoundRect(pad,pad,w-pad,pad+44*d,10*d,10*d,p);
        text(c,"FPV  /  CITY PARK",pad+10*d,pad+17*d,11,TEAL,Paint.Align.LEFT);
        text(c,String.format(Locale.US,"ALT %.1f m   HDG %03d°",Math.max(0,eye.y-.40),(int)heading),pad+10*d,pad+34*d,11,Color.WHITE,Paint.Align.LEFT);
        text(c,String.format(Locale.US,"%d / %d  GATES",gate,GATES.length),w-pad-10*d,pad+17*d,11,Color.WHITE,Paint.Align.RIGHT);
        String time=String.format(Locale.US,"%02d:%02d · %d HITS",elapsed/60000,elapsed/1000%60,bumps);
        text(c,(running?time:"READY · 0 HITS"),w-pad-10*d,pad+34*d,11,TEAL,Paint.Align.RIGHT);
        p.setColor(0xc0102936);c.drawRoundRect(pad,h-42*d,w-pad,h-9*d,9*d,9*d,p);
        String cue=!status.isEmpty()?status:complete?"COURSE COMPLETE · Reset for another run":!motors?"Start virtual motors to begin":tip();
        text(c,cue,w*.5f,h-21*d,Math.min(12f,w/d/31f),Color.WHITE,Paint.Align.CENTER);
        float x=w*.5f,y=h*.49f;
        p.setColor(0xbde9faf2);p.setStrokeWidth(1.2f*d);
        c.drawLine(x-13*d,y,x-5*d,y,p);c.drawLine(x+5*d,y,x+13*d,y,p);
        c.drawLine(x,y-8*d,x,y-4*d,p);c.drawCircle(x,y,1.25f*d,p);
    }
    private String tip() {
        if(gate>=GATES.length)return "Course complete";
        Gate f=GATES[gate];double dx=f.x-eye.x,dz=f.z-eye.z;
        if(dx*f.nx+dz*f.nz<0) return "Loop back to the approach side of the gate";
        double bearing=Math.toDegrees(Math.atan2(dx,dz));
        double delta=((bearing-heading+540)%360)-180;
        String turn=Math.abs(delta)<12 ? "↑" : delta>0 ? "→" : "←";
        return String.format(Locale.US,"%s %s · %.0f m · target ALT %.1f m",turn,f.name,Math.hypot(dx,dz),f.y);
    }
    private void text(Canvas c,String s,float x,float y,float sp,int color,Paint.Align align) {
        p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextAlign(align);p.setColor(color);p.setTextSize(sp*d);c.drawText(s,x,y,p);
    }
}

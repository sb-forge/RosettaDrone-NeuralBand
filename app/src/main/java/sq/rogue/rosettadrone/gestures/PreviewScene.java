package sq.rogue.rosettadrone.gestures;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.ArrayDeque;
import java.util.Locale;

/** A local, oblique projection of the simulator's positions, not a flight display. */
final class PreviewScene extends View {
    private static final int GRID=0xff28616b, CYAN=0xff75eaf1, WHITE=0xfff0f9fc, AMBER=0xffffc369;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final ArrayDeque<double[]> trail=new ArrayDeque<>();
    private final float density;
    private GesturePreviewModel model;
    private double e,n,h,bearing,range=180;
    private long frame;
    private float cx,cy,s;
    PreviewScene(Context c) {
        super(c); density=getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void show(GesturePreviewModel m) {
        if(model!=m) { trail.clear(); e=m.eastCm(); n=m.northCm(); h=m.altitudeCm(); bearing=m.heading(); range=180; frame=0; }
        model=m; invalidate();
    }
    private float x(double e,double n) { return cx+(float)(e*.87+n*.5)*s; }
    private float y(double e,double n,double h) { return cy+(float)(e*.28-n*.46-h*.82)*s; }
    private void line(Canvas c,float x1,float y1,float x2,float y2,int color,float width) {
        p.setColor(color); p.setStrokeWidth(width*density); c.drawLine(x1,y1,x2,y2,p);
    }
    private void text(Canvas c,String label,float x,float y,int color,float size) {
        p.setColor(color); p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL)); p.setTextSize(size*density); c.drawText(label,x,y,p);
    }
    private void arrow(Canvas c,float x,float y,float dx,float dy,int color) {
        double len=Math.hypot(dx,dy); if(len<2) return;
        float ux=(float)(dx/len),uy=(float)(dy/len),a=6*density;
        line(c,x,y,x+dx,y+dy,color,2);
        line(c,x+dx,y+dy,x+dx-a*(ux-uy*.65f),y+dy-a*(uy+ux*.65f),color,2);
        line(c,x+dx,y+dy,x+dx-a*(ux+uy*.65f),y+dy-a*(uy-ux*.65f),color,2);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c); if(model==null || getWidth()==0 || getHeight()==0)return;
        long now=SystemClock.uptimeMillis();
        double a=frame==0 ? 1 : 1-Math.exp(-Math.max(1,Math.min(50,now-frame))/65.0); frame=now;
        double te=model.eastCm(),tn=model.northCm(),th=model.altitudeCm();
        double turn=((model.heading()-bearing+540)%360+360)%360-180;
        e+=(te-e)*a; n+=(tn-n)*a; h+=(th-h)*a; bearing=(bearing+turn*a+360)%360;
        double target=Math.max(180, 1.65*Math.max(Math.abs(te),Math.max(Math.abs(tn),th)));
        range+=(target-range)*Math.min(1,a*1.6);
        cx=getWidth()*.48f; cy=getHeight()*.57f; s=(float)(Math.min(getWidth()*.46,getHeight()*.52)/range);
        p.setShader(new LinearGradient(0,0,0,getHeight(),0xff101e35,0xff123e44,Shader.TileMode.CLAMP));
        c.drawRect(0,0,getWidth(),getHeight(),p); p.setShader(null);
        double step=25*Math.pow(2,Math.max(0,Math.ceil(Math.log(range/200)/Math.log(2))));
        double extent=step*9;
        c.save(); c.clipRect(0,35*density,getWidth(),getHeight()-33*density);
        for(int i=-9;i<=9;i++) {
            double v=step*i; int tint=i==0?0xff46848b:GRID;
            line(c,x(v,-extent),y(v,-extent,0),x(v,extent),y(v,extent,0),tint,1);
            line(c,x(-extent,v),y(-extent,v,0),x(extent,v),y(extent,v,0),tint,1);
        }
        p.setColor(0xff76a8a9); p.setStrokeWidth(density); p.setStyle(Paint.Style.STROKE);
        c.drawOval(cx-13*density,cy-7*density,cx+13*density,cy+7*density,p); p.setStyle(Paint.Style.FILL);
        double[] pt=trail.peekLast();
        if(pt==null || Math.hypot(e-pt[0],n-pt[1])+Math.abs(h-pt[2])>3) {
            if(trail.size()==75)trail.removeFirst(); trail.addLast(new double[]{e,n,h});
        }
        pt=null; int i=0;
        for(double[] q:trail) { if(pt!=null) line(c,x(pt[0],pt[1]),y(pt[0],pt[1],pt[2]),x(q[0],q[1]),y(q[0],q[1],q[2]),((42+145*i/trail.size())<<24)|0x0075eaf1,2); pt=q; i++; }
        float px=x(e,n),gy=y(e,n,0),py=y(e,n,h);
        p.setColor(0xa5112027); c.drawOval(px-20*density,gy-7*density,px+20*density,gy+7*density,p);
        if(h>1){p.setPathEffect(new DashPathEffect(new float[]{4*density,4*density},0));line(c,px,gy,px,py,0xffa4cdd5,1.3f);p.setPathEffect(null);}
        double rad=Math.toRadians(bearing), fE=Math.sin(rad),fN=Math.cos(rad), rE=fN,rN=-fE;
        float dx=(float)(.87*fE+.5*fN),dy=(float)(.28*fE-.46*fN);
        float rx=(float)(.87*rE+.5*rN),ry=(float)(.28*rE-.46*rN);
        for(int f=-1;f<=1;f+=2)for(int r=-1;r<=1;r+=2){
            float ax=px+(f*dx+r*rx)*16*density,ay=py+(f*dy+r*ry)*16*density;
            line(c,px,py,ax,ay,0xffa2b3c5,2.4f);
            p.setColor(model.started()?0xffd0f7fc:0xff7f9ba9); c.drawOval(ax-9*density,ay-4*density,ax+9*density,ay+4*density,p);
            p.setColor(0xff24394d); c.drawOval(ax-5*density,ay-2*density,ax+5*density,ay+2*density,p);
        }
        p.setColor(WHITE); c.drawOval(px-9*density,py-5*density,px+9*density,py+5*density,p);
        arrow(c,px,py,dx*29*density,dy*29*density,AMBER);
        double vE=fE*model.forwardSpeed()+rE*model.rightSpeed(), vN=fN*model.forwardSpeed()+rN*model.rightSpeed();
        float vx=(float)(.87*vE+.5*vN),vy=(float)(.28*vE-.46*vN-.82*model.verticalSpeed());
        double magnitude=Math.hypot(vx,vy);
        if(magnitude>0) { float factor=(float)(Math.min(77,8+magnitude*.63)/magnitude)*density; arrow(c,px,py,vx*factor,vy*factor,CYAN); }
        c.restore();
        p.setColor(0xff101e35); c.drawRect(0,0,getWidth(),35*density,p); c.drawRect(0,getHeight()-33*density,getWidth(),getHeight(),p);
        text(c,"SIMULATION  /  FLIGHT LAB",12*density,23*density,WHITE,11);
        String altitude=String.format(Locale.getDefault(),"%.2f m  ALT",h/100);
        p.setTextSize(11*density); text(c,altitude,getWidth()-12*density-p.measureText(altitude),23*density,CYAN,11);
        text(c,"◆  Heading    →  Velocity",12*density,getHeight()-12*density,0xffd7e8f4,11);
        int speed=(int)Math.round(Math.hypot(Math.hypot(model.forwardSpeed(),model.rightSpeed()),model.verticalSpeed()));
        String speedLabel=speed+" cm/s"; p.setTextSize(12*density);
        text(c,speedLabel,getWidth()-12*density-p.measureText(speedLabel),getHeight()-12*density,CYAN,12);
        if(Math.abs(te-e)+Math.abs(tn-n)+Math.abs(th-h)>.05 || Math.abs(turn)>.15 || Math.abs(target-range)>.2) postInvalidateOnAnimation();
    }
}

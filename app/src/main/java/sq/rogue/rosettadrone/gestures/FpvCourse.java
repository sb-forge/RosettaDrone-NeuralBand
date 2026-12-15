package sq.rogue.rosettadrone.gestures;

/** Local simulation game. North is +z, east +x. No aircraft or Android dependencies. */
final class FpvCourse {
    // Scale the playground so the same gesture steps feel usable in both views.
    static final double SCALE = .035, LIMIT = 56, MAX_Y = 24, DRONE_RADIUS = .29;
    static final class Pt {
        final double x,y,z;
        Pt(double x,double y,double z) {this.x=x;this.y=y;this.z=z;}
        Pt at(Pt end,double t) {return new Pt(x+(end.x-x)*t,y+(end.y-y)*t,z+(end.z-z)*t);}
    }
    static final Pt ORIGIN=new Pt(0,0,0);
    static final class Gate {
        final double x,y,z,halfW,halfH,heading,nx,nz;
        final String name;
        Gate(double x,double y,double z,double w,double h,int bearing,String name) {
            this.x=x;this.y=y;this.z=z;halfW=w/2;halfH=h/2;heading=bearing;this.name=name;
            nx=Math.sin(Math.toRadians(bearing)); nz=Math.cos(Math.toRadians(bearing));
        }
        Pt point(double right,double up,double depth) {return new Pt(x+right*nz+depth*nx,y+up,z-right*nx+depth*nz);}
        double crossing(Pt a,Pt b) {
            double da=(a.x-x)*nx+(a.z-z)*nz, db=(b.x-x)*nx+(b.z-z)*nz;
            if (da>=-1e-8 || db< -1e-8) return Double.POSITIVE_INFINITY;
            double t=-da/(db-da);
            Pt q=a.at(b,t);
            double lateral=(q.x-x)*nz-(q.z-z)*nx;
            return Math.abs(lateral)<=halfW-DRONE_RADIUS && Math.abs(q.y-y)<=halfH-DRONE_RADIUS
                    ? t : Double.POSITIVE_INFINITY;
        }
    }
    static final class Solid {
        final double x0,y0,z0,x1,y1,z1;
        Solid(double x0,double y0,double z0,double x1,double y1,double z1) {
            this.x0=x0;this.y0=y0;this.z0=z0;this.x1=x1;this.y1=y1;this.z1=z1;
        }
        double hit(Pt a,Pt b) {
            double enter=0, leave=1;
            for (int axis=0;axis<3;axis++) {
                double origin=axis==0?a.x:axis==1?a.y:a.z;
                double end=axis==0?b.x:axis==1?b.y:b.z;
                double min=(axis==0?x0:axis==1?y0:z0)-DRONE_RADIUS;
                double max=(axis==0?x1:axis==1?y1:z1)+DRONE_RADIUS;
                double d=end-origin;
                if (Math.abs(d)<1e-9) {if (origin<min || origin>max) return Double.POSITIVE_INFINITY;continue;}
                double lo=(min-origin)/d, hi=(max-origin)/d;
                enter=Math.max(enter,Math.min(lo,hi));leave=Math.min(leave,Math.max(lo,hi));
                if (enter>leave) return Double.POSITIVE_INFINITY;
            }
            return enter;
        }
    }
    static final Gate[] GATES={
            new Gate(0,1.8,5,4,3.2,0,"Lift off"),
            new Gate(0,2.4,12,4,3.2,0,"Through the square"),
            new Gate(6,3,17,5,3.4,90,"Turn east"),
            new Gate(16,3.7,17,4.4,3.4,90,"Cross the avenue"),
            new Gate(21,3.0,23,4.4,3.4,0,"Into the park"),
            new Gate(21,2.0,32,5,3.2,0,"Park finish")
    };
    static final float[][] HOUSES={
            {-9,0,5,4.9f,4.8f,5.4f},{7.8f,0,4.8f,5.5f,5.2f,6},{-9,0,14.4f,5.5f,5.5f,6.2f},
            {6,0,9.3f,4.8f,5.5f,4.6f},{13,0,8.5f,5,6.8f,6.0f},{21,0,10,5.3f,5.2f,5.5f},
            {29,0,12,5.8f,6.6f,6.3f},{-8,0,24,5.8f,5.7f,6.4f},{2,0,25.5f,5.8f,7.8f,5.8f},
            {10,0,25.5f,6.2f,5.6f,5.7f},{31,0,25,5.1f,6.2f,5.4f},{32,0,34,6.0f,5.5f,6.0f},
            {-12,0,34,6.4f,6,6},{0,0,37,5.8f,6.7f,5.8f},{9.5f,0,38,5.8f,7.3f,5.8f}};
    static final float[][] TREES={
            {-3.8f,2},{3.6f,2.6f},{-4.4f,10.8f},{3.6f,12.7f},{-5.0f,19.5f},{-1.6f,23.5f},
            {4.9f,21.5f},{12.6f,20.8f},{17,24.5f},{17.3f,29.3f},{17.5f,34},{24.8f,22},
            {25.4f,27.1f},{25,32},{20.5f,38},{25,37},{13.6f,34.8f},{-4,31},{33,20},{-15,12},
            {-14,20},{-13,28},{36,36},{36,24},{-6,43},{25,43},{10,44}};
    static final float[][] CARS={{-2.0f,9,0},{2.1f,14.8f,0},{8.5f,15.2f,90},{13,18.8f,90},
            {18,15.4f,90},{26.8f,18.8f,90},{22.9f,27.4f,0},{19.1f,34,0},{-2.1f,19.4f,0}};
    private static final java.util.List<Solid> SOLIDS=new java.util.ArrayList<>();
    static {
        for (float[] h:HOUSES) SOLIDS.add(new Solid(h[0]-h[3]/2,0,h[2]-h[5]/2,h[0]+h[3]/2,h[4]+1.7,h[2]+h[5]/2));
        for (float[] t:TREES) {
            SOLIDS.add(new Solid(t[0]-.2,0,t[1]-.2,t[0]+.2,1.55,t[1]+.2));
            SOLIDS.add(new Solid(t[0]-.9,1.5,t[1]-.9,t[0]+.9,3.75,t[1]+.9));
        }
        for (float[] car:CARS) {
            double x=car[2]==0?.73:1.55,z=car[2]==0?1.55:.73;
            SOLIDS.add(new Solid(car[0]-x,0,car[1]-z,car[0]+x,1.07,car[1]+z));
        }
    }
    static final class Run {
        int next, bumps;
        long startedAt, finishedAt;
        Pt anchor=ORIGIN;
        double anchorHeading;
        private Pt last;
        void rebase(Pt p) {last=p;}
        void reset() {next=bumps=0;startedAt=finishedAt=0;last=anchor=ORIGIN;anchorHeading=0;}
        long elapsed(long now) {return startedAt==0?0:Math.max(0,(finishedAt==0?now:finishedAt)-startedAt);}
        boolean update(Pt p, boolean motors, long now) {
            if (last==null || !motors) {last=p;return false;}
            if (p.x==last.x && p.y==last.y && p.z==last.z) return false;
            if (startedAt==0 && p.y>.35) startedAt=now;
            double obstacle=Double.POSITIVE_INFINITY;
            for (Solid s:SOLIDS) obstacle=Math.min(obstacle,s.hit(last,p));
            if (Math.abs(p.x)>LIMIT || Math.abs(p.z)>LIMIT || p.y>MAX_Y) obstacle=Math.min(1,obstacle);
            if (next<GATES.length) {
                Gate g=GATES[next];
                if (g.crossing(last,p)<obstacle) {
                    ++next; anchor=g.point(0,0,.65);anchorHeading=g.heading;
                    if (next==GATES.length) finishedAt=now;
                }
            }
            if (obstacle<=1) {bumps++;last=anchor;return true;}
            last=p;return false;
        }
    }
}

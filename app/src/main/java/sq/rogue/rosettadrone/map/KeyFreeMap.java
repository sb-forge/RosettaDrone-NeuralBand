package sq.rogue.rosettadrone.map;

import android.graphics.Bitmap;
import android.graphics.PorterDuff;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import androidx.annotation.DrawableRes;
import androidx.appcompat.content.res.AppCompatResources;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Overlay;
import org.osmdroid.events.MapEventsReceiver;

import java.util.ArrayList;
import java.util.List;

/** Small map facade shared by the preview and both waypoint editors. */
public final class KeyFreeMap {
    public static final String MODE_PREF = "pref_maptype_mode";
    public static final String STREET = "0";
    public static final String GRID = "4";

    private final MapView view;
    private final List<Overlay> features = new ArrayList<>();
    private OnMapClickListener clickListener;

    KeyFreeMap(MapView view) {
        this.view = view;
        view.getOverlays().add(new MapEventsOverlay(new MapEventsReceiver() {
            @Override public boolean singleTapConfirmedHelper(GeoPoint point) {
                if (clickListener == null) return false;
                clickListener.onMapClick(new LatLng(point.getLatitude(), point.getLongitude()));
                return true;
            }
            @Override public boolean longPressHelper(GeoPoint point) { return false; }
        }));
    }

    public interface OnMapClickListener { void onMapClick(LatLng point); }
    public interface OnMapReadyCallback { void onMapReady(KeyFreeMap map); }

    public void setOnMapClickListener(OnMapClickListener listener) { clickListener = listener; }

    public void moveCamera(CameraUpdate update) {
        if (update.zoom != null) view.getController().setZoom(update.zoom);
        if (update.center != null) view.getController().setCenter(update.center.toGeoPoint());
    }

    public Marker addMarker(MarkerOptions options) {
        org.osmdroid.views.overlay.Marker overlay = new org.osmdroid.views.overlay.Marker(view);
        overlay.setPosition(options.position.toGeoPoint());
        if (options.title != null) overlay.setTitle(options.title);
        if (options.icon != null) {
            Drawable drawable = options.icon.resolve(view);
            if (drawable != null) overlay.setIcon(drawable);
        }
        overlay.setAnchor(0.5f, options.icon != null && options.icon.tint == null ? 0.5f : 1f);
        if (options.title == null) overlay.setOnMarkerClickListener((marker, map) -> true);
        add(overlay);
        return new Marker(overlay);
    }

    public Polyline addPolyline(PolylineOptions options) {
        org.osmdroid.views.overlay.Polyline overlay = new org.osmdroid.views.overlay.Polyline(view);
        overlay.setPoints(options.points);
        overlay.getOutlinePaint().setColor(options.color);
        overlay.getOutlinePaint().setStrokeWidth(options.width);
        add(overlay);
        return new Polyline(overlay);
    }

    public void clear() {
        for (Overlay overlay : features) {
            if (overlay instanceof org.osmdroid.views.overlay.Marker)
                ((org.osmdroid.views.overlay.Marker) overlay).closeInfoWindow();
            view.getOverlays().remove(overlay);
        }
        features.clear();
        view.invalidate();
    }

    private void add(Overlay overlay) {
        features.add(overlay);
        view.getOverlays().add(overlay);
        view.invalidate();
    }

    private void remove(Overlay overlay) {
        features.remove(overlay);
        view.getOverlays().remove(overlay);
        view.invalidate();
    }

    public final class Marker {
        private final org.osmdroid.views.overlay.Marker overlay;
        private Marker(org.osmdroid.views.overlay.Marker overlay) { this.overlay = overlay; }
        public void remove() { overlay.closeInfoWindow(); KeyFreeMap.this.remove(overlay); }
        public void setRotation(float clockwise) { overlay.setRotation(-clockwise); view.invalidate(); }
    }

    public final class Polyline {
        private final org.osmdroid.views.overlay.Polyline overlay;
        private Polyline(org.osmdroid.views.overlay.Polyline overlay) { this.overlay = overlay; }
        public void remove() { KeyFreeMap.this.remove(overlay); }
    }

    public static final class LatLng {
        private static final double MAX_MERCATOR_LAT = 85.05112878;
        public final double latitude;
        public final double longitude;
        public LatLng(double latitude, double longitude) {
            this.latitude = Math.max(-90.0, Math.min(90.0, latitude));
            this.longitude = longitude >= -180.0 && longitude < 180.0 ? longitude
                    : ((longitude + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
        }
        GeoPoint toGeoPoint() {
            return new GeoPoint(Math.max(-MAX_MERCATOR_LAT, Math.min(MAX_MERCATOR_LAT, latitude)), longitude);
        }
    }

    public static final class CameraUpdate {
        private final LatLng center;
        private final Double zoom;
        private CameraUpdate(LatLng center, Double zoom) { this.center = center; this.zoom = zoom; }
    }

    public static final class CameraUpdateFactory {
        public static CameraUpdate newLatLng(LatLng center) { return new CameraUpdate(center, null); }
        public static CameraUpdate newLatLngZoom(LatLng center, float zoom) { return new CameraUpdate(center, (double) zoom); }
        public static CameraUpdate zoomTo(float zoom) { return new CameraUpdate(null, (double) zoom); }
    }

    public static final class MarkerOptions {
        private LatLng position;
        private String title;
        private Icon icon;
        public MarkerOptions position(LatLng position) { this.position = position; return this; }
        public MarkerOptions title(String title) { this.title = title; return this; }
        public MarkerOptions icon(Icon icon) { this.icon = icon; return this; }
    }

    public static final class PolylineOptions {
        private final List<GeoPoint> points = new ArrayList<>();
        private float width;
        private int color;
        public PolylineOptions add(LatLng... coordinates) {
            for (LatLng point : coordinates) points.add(point.toGeoPoint());
            return this;
        }
        public PolylineOptions width(float width) { this.width = width; return this; }
        public PolylineOptions color(int color) { this.color = color; return this; }
    }

    public static final class Icon {
        private final Bitmap bitmap;
        @DrawableRes private final int resource;
        private final Integer tint;
        private Icon(Bitmap bitmap, int resource, Integer tint) { this.bitmap = bitmap; this.resource = resource; this.tint = tint; }
        private Drawable resolve(MapView view) {
            if (bitmap != null) return new BitmapDrawable(view.getResources(), bitmap);
            Drawable drawable = AppCompatResources.getDrawable(view.getContext(), resource);
            if (drawable != null && tint != null) drawable.mutate().setColorFilter(tint, PorterDuff.Mode.SRC_IN);
            return drawable;
        }
    }

    public static final class BitmapDescriptorFactory {
        public static Icon waypointPin() {
            return new Icon(null, org.osmdroid.library.R.drawable.marker_default, 0xff1565c0);
        }
        public static Icon fromResource(@DrawableRes int resource) { return new Icon(null, resource, null); }
        public static Icon fromBitmap(Bitmap bitmap) { return new Icon(bitmap, 0, null); }
    }
}

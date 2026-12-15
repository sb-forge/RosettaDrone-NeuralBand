package sq.rogue.rosettadrone.map;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.TilesOverlay;

import java.io.File;
import java.util.concurrent.TimeUnit;

import sq.rogue.rosettadrone.BuildConfig;
import sq.rogue.rosettadrone.R;

public final class KeyFreeMapFragment extends Fragment {
    private MapView view;
    private KeyFreeMap map;
    private TextView attribution;

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        Context context = requireContext();
        Configuration.getInstance().setUserAgentValue("RosettaDrone/" + BuildConfig.VERSION_NAME
                + " (+https://github.com/RosettaDrone/rosettadrone)");
        File base = new File(context.getFilesDir(), "maptiles");
        File cache = new File(base, "cache");
        cache.mkdirs();
        Configuration.getInstance().setOsmdroidBasePath(base);
        Configuration.getInstance().setOsmdroidTileCache(cache);
        Configuration.getInstance().setTileFileSystemCacheMaxBytes(128L * 1024 * 1024);
        Configuration.getInstance().setTileFileSystemCacheTrimBytes(96L * 1024 * 1024);
        // osmdroid reads HTTP Cache-Control/Expires; keep its fallback at least 7 days.
        Configuration.getInstance().setExpirationOverrideDuration(null);
        Configuration.getInstance().setExpirationExtendedDuration(TimeUnit.DAYS.toMillis(0));

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        boolean gridOnly = KeyFreeMap.GRID.equals(prefs.getString(KeyFreeMap.MODE_PREF, KeyFreeMap.STREET));
        view = new MapView(context);
        view.setTileSource(new XYTileSource("OSM", 0, 19, 256, ".png",
                new String[]{"https://tile.openstreetmap.org/"}, "© OpenStreetMap contributors"));
        view.setMultiTouchControls(true);
        view.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
        view.setVerticalMapRepetitionEnabled(false);
        TilesOverlay tiles = view.getOverlayManager().getTilesOverlay();
        tiles.setLoadingBackgroundColor(0xffe6edf2);
        tiles.setLoadingLineColor(0xffadbbc5);
        FrameLayout root = new FrameLayout(context);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        attribution = new TextView(context);
        attribution.setText(R.string.map_osm_attribution);
        attribution.setTextColor(Color.BLACK);
        attribution.setBackgroundColor(0xddffffff);
        attribution.setTextSize(10);
        attribution.setPadding(3, 0, 3, 0);
        root.addView(attribution, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
        map = new KeyFreeMap(view);
        applyMode(gridOnly);
        return root;
    }

    public void getMapAsync(@NonNull KeyFreeMap.OnMapReadyCallback callback) {
        // Called by the host after synchronous inflation of its layout fragment.
        if (map != null) callback.onMapReady(map);
    }

    private void applyMode(boolean gridOnly) {
        view.setUseDataConnection(!gridOnly);
        // In offline-grid mode show an explicit no-basemap background, not cached street tiles.
        view.getOverlayManager().getTilesOverlay().setEnabled(!gridOnly);
        view.setBackgroundColor(0xffe6edf2);
        attribution.setText(gridOnly ? R.string.map_no_basemap : R.string.map_osm_attribution);
        view.invalidate();
    }

    @Override public void onResume() {
        super.onResume();
        if (view == null) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        applyMode(KeyFreeMap.GRID.equals(prefs.getString(KeyFreeMap.MODE_PREF, KeyFreeMap.STREET)));
        view.onResume();
    }

    @Override public void onPause() {
        if (view != null) view.onPause();
        super.onPause();
    }

    @Override public void onDestroyView() {
        view = null;
        map = null;
        attribution = null;
        super.onDestroyView();
    }
}

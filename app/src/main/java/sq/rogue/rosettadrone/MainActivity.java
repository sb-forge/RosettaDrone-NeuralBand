package sq.rogue.rosettadrone;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.usb.UsbManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.format.DateFormat;
import android.util.Log;
import android.util.TypedValue;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.Toast;
import android.widget.TextView;
import android.view.Gravity;
import java.util.concurrent.atomic.AtomicBoolean;

import com.MAVLink.MAVLinkPacket;
import com.MAVLink.Messages.MAVLinkMessage;
import com.MAVLink.Parser;

import sq.rogue.rosettadrone.map.KeyFreeMap.CameraUpdateFactory;
import sq.rogue.rosettadrone.map.KeyFreeMap;
import sq.rogue.rosettadrone.map.KeyFreeMap.OnMapReadyCallback;
import sq.rogue.rosettadrone.map.KeyFreeMapFragment;
import sq.rogue.rosettadrone.map.KeyFreeMap.BitmapDescriptorFactory;
import sq.rogue.rosettadrone.map.KeyFreeMap.LatLng;
import sq.rogue.rosettadrone.map.KeyFreeMap.Marker;
import sq.rogue.rosettadrone.map.KeyFreeMap.MarkerOptions;
import sq.rogue.rosettadrone.map.KeyFreeMap.Polyline;
import sq.rogue.rosettadrone.map.KeyFreeMap.PolylineOptions;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.ref.WeakReference;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.PortUnreachableException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Timer;
import java.util.TimerTask;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.preference.PreferenceManager;
import dji.common.camera.SettingsDefinitions;
import dji.common.error.DJIError;
import dji.common.error.DJISDKError;
import dji.common.flightcontroller.LocationCoordinate3D;
import dji.common.mission.waypoint.Waypoint;
import dji.common.mission.waypoint.WaypointMission;
import dji.common.model.LocationCoordinate2D;
import dji.common.product.Model;
import dji.sdk.base.BaseComponent;
import dji.sdk.base.BaseProduct;
import dji.sdk.camera.VideoFeeder;
import dji.sdk.codec.DJICodecManager;
import dji.sdk.media.FetchMediaTaskScheduler;
import dji.sdk.media.MediaFile;
import dji.sdk.media.MediaManager;
import dji.sdk.products.Aircraft;
import dji.sdk.sdkmanager.DJISDKInitEvent;
import dji.sdk.sdkmanager.DJISDKManager;
import sq.rogue.rosettadrone.logs.LogFragment;
import sq.rogue.rosettadrone.settings.SettingsActivity;
import sq.rogue.rosettadrone.settings.Waypoint1Activity;
import sq.rogue.rosettadrone.settings.Waypoint2Activity;
import sq.rogue.rosettadrone.video.NativeHelper;
import sq.rogue.rosettadrone.video.VideoService;

import static com.google.android.material.snackbar.Snackbar.LENGTH_LONG;

//public class MainActivity extends AppCompatActivity implements OnMapReadyCallback, KeyFreeMap.OnMapClickListener {
public class MainActivity extends AppCompatActivity implements OnMapReadyCallback {
    private final static int RESULT_SETTINGS = 1001;
    private final static int RESULT_HELP = 1002;

    private enum FocusedView {
        VideoFeed,
        Map,
    }
    private static FocusedView focusedView = FocusedView.VideoFeed;

    public static boolean FLAG_PREFS_CHANGED = false;
    public static List<String> changedSettings = new ArrayList<String>();

    // TODO: DEPRECATE: Use changedSettings
    public static boolean FLAG_VIDEO_ADDRESS_CHANGED = false;
    public static boolean FLAG_TELEMETRY_ADDRESS_CHANGED = false;
    public static boolean FLAG_DRONE_ID_CHANGED = false;
    public static boolean FLAG_DRONE_RTL_ALTITUDE_CHANGED = false;
    public static boolean FLAG_DRONE_SMART_RTL_CHANGED = false;
    public static boolean FLAG_DRONE_LEDS_CHANGED = false;
    public static boolean FLAG_DRONE_MULTI_MODE_CHANGED = false;
    public static boolean FLAG_DRONE_COLLISION_AVOIDANCE_CHANGED = false;
    public static boolean FLAG_DRONE_UPWARD_AVOIDANCE_CHANGED = false;
    public static boolean FLAG_DRONE_LANDING_PROTECTION_CHANGED = false;
    public static boolean FLAG_DRONE_FLIGHT_PATH_MODE_CHANGED = false;
    public static boolean FLAG_DRONE_MAX_HEIGHT_CHANGED = false;
    public static boolean FLAG_APP_NAME_CHANGED = false;
    public static boolean FLAG_APP_REPORT_EMAIL = false;

    private KeyFreeMap aMap;
    private double droneLocationLat, droneLocationLng;
    private Marker droneMarker = null;
    private Marker gcsMarker = null;
    private Marker gotoMarker = null;

    private BaseProduct mProduct;
    private Model mProductModel;
    private final String TAG = MainActivity.class.getSimpleName();
    private final int GCS_TIMEOUT_mSEC = 2000;
    private Handler mDJIHandler;
    private Handler mUIHandler;
    private LogFragment logDJI;
    private LogFragment logOutbound;
    private LogFragment logInbound;
    private int navState = -1;
    private String mNewOutbound = "";
    private String mNewInbound = "";
    private String mNewDJI = "";
    public  DroneModel mModel;
    private volatile DatagramSocket externalVideoSocket;
    private volatile boolean activityDestroyed;
    private boolean screenResumed, flightScreenReady;
    private final Handler connectionHandler = new Handler(Looper.getMainLooper());
    private final Runnable startupRetry = this::tryOpenFlightScreen;
    private final Runnable connectionRetry = this::tryAircraftSetup;
    private boolean aircraftSetup, connectionRetryPending;
    private int connectionAttempts;
    private LocationManager locationManager;
    private double m_host_lat = -500;
    private double m_host_lon = -500;

    public MAVLinkReceiver mMavlinkReceiver;
    private static MainActivity bandOwner;
    private volatile BandFlightPanel bandFlight;

    String bandContextBlock() {
        if (RDApplication.isTestMode || RDApplication.getSim()) return "Gestures require real flight mode";
        if (mModel==null) return "Waiting for aircraft initialization";
        if (mModel.isKnownBandSwitchModeForbidden()) return "RC mode switch not supported · select Normal";
        return null;
    }
    boolean bandSafetyLocked() { return mModel==null || stat; }
    void unlockSafetyForBand() { setSafeMode(false, false); }
    void lockSafetyAfterBandStartup() { setSafeMode(true, false); }
    boolean bandAllowed() { return bandContextBlock()==null && !bandSafetyLocked(); }
    synchronized boolean claimBandFlight() {
        if (!bandAllowed() || mModel.inMotion() || mModel.mAutonomy || mModel.legacyVirtualStickBusy()) return false;
        synchronized (MainActivity.class) {
            if (bandOwner!=null) return false;
            bandOwner=this;
            return true;
        }
    }
    void freeBandFlight() { synchronized (MainActivity.class) { if (bandOwner==this) bandOwner=null; } }
    static boolean bandControlsAircraft() { synchronized (MainActivity.class) { return bandOwner!=null; } }
    void onBandHardware(dji.common.remotecontroller.HardwareState state) {
        BandFlightPanel panel=bandFlight;
        if (panel!=null) panel.hardware(state);
    }
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        long start=DebugJournal.touchDown("MainActivity",event,hasWindowFocus());
        boolean handled=super.dispatchTouchEvent(event);
        DebugJournal.touchDone("MainActivity",start,handled);
        return handled;
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused && bandFlight!=null) bandFlight.disable("Flight screen lost focus");
    }
    private Parser mMavlinkParser;
    private GCSCommunicatorAsyncTask mGCSCommunicator;
    private boolean connectivityHasChanged = false;
    private boolean shouldConnect = false;
    private boolean gui_enabled = true;
    private Button mBtnSafety;
    private boolean stat = false; // Is it safe to takeoff...

    public SharedPreferences prefs;
    public SharedPreferences sharedPreferences;

    // TODO: Move to VideoService
    public boolean useCustomDecoder = true; // Can be disabled by a video plugin
    public boolean useOutputSurface = true; // Can be disabled by a video plugin
    private boolean mExternalVideoOut = true;
    private String mvideoIPString;
    private int videoPort;
    private int mVideoBitrate = 2;
    private int mEncodeSpeed = 2;
    private VideoService videoService = null;
    private boolean mIsBound;
    private int m_videoMode = 1;
    private int shownVideoWidth, shownVideoHeight;
    private final AtomicBoolean videoFitQueued = new AtomicBoolean();
    private final Runnable videoFit = this::fitPreviewFromVideo;

    private VideoFeeder.VideoFeed standardVideoFeeder;
    protected VideoFeeder.VideoDataListener mReceivedVideoDataListener;
    private TextureView videostreamPreviewTtView;
    public volatile DJICodecManager mCodecManager;
    private boolean mIsTranscodedVideoFeedNeeded = false;


    public static WaypointMission.Builder waypointMissionBuilder;
    private List<Waypoint> waypointList = new ArrayList<>();
    private List<Polyline> m_line = new ArrayList<>();
    private LatLng m_lastPos;

    public List<MediaFile> mediaFileList = new ArrayList<MediaFile>();
    private MediaManager mMediaManager;
    private MediaManager.FileListState currentFileListState = MediaManager.FileListState.UNKNOWN;
    private FetchMediaTaskScheduler scheduler;
    public String last_downloaded_file;
    public boolean downloadError = false;
    public int lastDownloadedIndex = -1;

    public PluginManager pluginManager = new PluginManager(this);

    public static boolean changedSetting(String settingId) {
        return changedSettings.indexOf(settingId) != -1;
    }

    private Runnable djiUpdateRunnable = () -> {
        Intent intent = new Intent(DJISimulatorApplication.FLAG_CONNECTION_CHANGE);
        sendBroadcast(intent);
    };

    private Runnable RunnableUpdateUI = new Runnable() {
        // We have to update UI from here because we can't update the UI from the
        // drone/GCS handling threads

        @Override
        public void run() {
            if (!gui_enabled) {
                try {
                    if (!mNewDJI.equals("")) {
                        logDJI.appendLogText(mNewDJI);
                        mNewDJI = "";
                    }
                    if (!mNewOutbound.equals("")) {
                        logOutbound.appendLogText(mNewOutbound);
                        mNewOutbound = "";
                    }
                    if (!mNewInbound.equals("")) {
                        logInbound.appendLogText(mNewInbound);
                        mNewInbound = "";
                    }
                } catch (Exception e) {
                    Log.d(TAG, "exception", e);
                }
            }
            mUIHandler.postDelayed(this, 500);
        }
    };

    private void initLocationManager() {
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        LocationListener locationListener = new MyLocationListener();

        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(this,
                        Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "Missing right to access GPS location!");
        } else {
            locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 5000, 10, locationListener);
        }
    }

    public String getGCSAddress() {
        String gcsAddress;
        if (sharedPreferences.getBoolean("pref_external_gcs", false)) {
            gcsAddress = sharedPreferences.getString("pref_gcs_ip", "127.0.0.1");
        } else {
            gcsAddress = "127.0.0.1";
        }

        return gcsAddress;
    }

    /**
     * Reads the settings and binds the VideoService
     */
    private void initVideoService() {
        if(!useCustomDecoder) return;

        Log.e(TAG, "initVideoService");

        mvideoIPString = getVideoIP();
        Log.e(TAG, "IP Address: " + mvideoIPString);

        videoPort = Integer.parseInt(Objects.requireNonNull(sharedPreferences.getString("pref_video_port", "5600")));
        mVideoBitrate = Integer.parseInt(Objects.requireNonNull(sharedPreferences.getString("pref_video_bitrate", "2")));
        mEncodeSpeed = Integer.parseInt(Objects.requireNonNull(sharedPreferences.getString("pref_encode_speed", "2")));


        Intent intent = new Intent(this, VideoService.class);

        // BUG: "Not allowed to start service Intent" "app is in background"
        this.startService(intent);
        //this.startForegroundService(intent); // For API level 26


        // Establish a connection with the service.  We use an explicit
        // class name because we want a specific service implementation that
        // we know will be running in our own process (and thus won't be
        // supporting component replacement by other applications).
        Log.e(TAG, "doBindService");
        bindService(new Intent(this, VideoService.class), mConnection, Context.BIND_AUTO_CREATE);
        mIsBound = true;

        mIsTranscodedVideoFeedNeeded = isTranscodedVideoFeedNeeded();
        if (mIsTranscodedVideoFeedNeeded) {
            // The one were we get transcode data...
            VideoFeeder.getInstance().setTranscodingDataRate(mVideoBitrate);
            logMessageDJI("set rate to " + mVideoBitrate);
        }
    }

    // After the service has started...
    private ServiceConnection mConnection = new ServiceConnection() {

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            Log.e(TAG, "onServiceConnected  " + mvideoIPString);
            videoService = ((VideoService.LocalBinder) iBinder).getInstance();
            videoService.setParameters(mvideoIPString, videoPort, mVideoBitrate, mEncodeSpeed);

            if (prefs.getBoolean("pref_enable_dualvideo", true)) {
                videoService.setDualVideo(true);
            } else {
                videoService.setDualVideo(false);
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            Log.e(TAG, "onServiceDisconnected");
            videoService = null;
        }
    };

    /**
     * onResume is called whenever RosettaDrone takes the foreground. This happens if we open the
     * RosettaDrone application or return from the preferences window. Need to rebind to the AIDL service.
     */
    @Override
    protected void onResume() {
        Log.e(TAG, "onResume()");
        super.onResume();
        screenResumed = true;
        if (!flightScreenReady) { tryOpenFlightScreen(); return; }
        if (!aircraftSetup) onDroneConnected();
        resumeFlightScreen();
    }

    private void resumeFlightScreen() {
        setDroneParameters();

        /*
        if (mDroneDetails != null) {
            String droneID = prefs.getString("pref_drone_id", "1");
            String rtlAlt = prefs.getString("pref_drone_rtl_altitude", "60") + "m";

            float dronebattery = mMavlinkReceiver.mModel.get_drone_battery_prosentage();
            float controlerbattery = mMavlinkReceiver.mModel.get_controller_battery_prosentage();

            String text = "Drone Battery:       " + "\t\t" + dronebattery + "%"  + "\t" + "ID: " + "\t\t" + droneID + System.getProperty("line.separator") +
                    "Controller Battery:  " + "\t" + controlerbattery + "%"  + "\t" + "RTL:" + "\t" + rtlAlt;

            mDroneDetails.setText(text);
        }
        */

        resumeVideo();
        pluginManager.resume();
    }

    void resumeVideo() {
        mExternalVideoOut = prefs.getBoolean("pref_enable_video", true);

        // We should rather use multicast...
        if (videoService != null) {
            if (prefs.getBoolean("pref_enable_dualvideo", true)) {
                videoService.setDualVideo(true);
            } else {
                videoService.setDualVideo(false);
            }
        }

        videostreamPreviewTtView.setSurfaceTextureListener(mSurfaceTextureListener);
        if ( mModel.m_camera != null) {
            if (mExternalVideoOut) {
                if (mIsTranscodedVideoFeedNeeded) {
                    if (standardVideoFeeder != null) {
                        for (VideoFeeder.VideoDataListener listener : standardVideoFeeder.getListeners()) {
                            standardVideoFeeder.removeVideoDataListener(listener);
                        }
                        standardVideoFeeder.addVideoDataListener(mReceivedVideoDataListener);
                    }
                } else {
                    final VideoFeeder.VideoFeed videoFeed = VideoFeeder.getInstance().getPrimaryVideoFeed();
                    for (VideoFeeder.VideoDataListener listener : videoFeed.getListeners()) {
                        videoFeed.removeVideoDataListener(listener);
                    }
                    videoFeed.addVideoDataListener(mReceivedVideoDataListener);
                }
            } else {
                if (mIsTranscodedVideoFeedNeeded) {
                    if (standardVideoFeeder != null) {
                        standardVideoFeeder.removeVideoDataListener(mReceivedVideoDataListener);
                    }
                } else {
                    VideoFeeder.getInstance().getPrimaryVideoFeed().removeVideoDataListener(mReceivedVideoDataListener);
                }
            }
        }
    }

    /**
     * Called whenever RosettaDrone leaves the foreground, such as when the home button is pressed or
     * we enter the preferences/settings screen. We unbind the AIDL service since we don't need it if we're not
     * currently within RosettaDrone.
     * NOTE: Pressing the back button from the RosettaDrone application also calls onDestroy.
     */
    @Override
    protected void onPause() {
        Log.e(TAG, "onPause()");
        screenResumed = false;
        connectionHandler.removeCallbacks(startupRetry);
        connectionHandler.removeCallbacks(connectionRetry);
        connectionRetryPending = false;
        if (bandFlight!=null) bandFlight.disable("Flight screen left");
        super.onPause();
        if (flightScreenReady) pluginManager.pause();
    }

    @Override
    protected void onStop() {
        Log.e(TAG, "onStop");
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        Log.e(TAG, "onDestroy");

        sendDroneDisconnected();
        closeGCSCommunicator();

        if (mUIHandler != null) {
            mUIHandler.removeCallbacksAndMessages(null);
        }

        if (mDJIHandler != null) {
            mDJIHandler.removeCallbacksAndMessages(null);
        }

        if (mReceivedVideoDataListener != null && !RDApplication.isTestMode) {
            if (standardVideoFeeder != null) standardVideoFeeder.removeVideoDataListener(mReceivedVideoDataListener);
            VideoFeeder feeder = VideoFeeder.getInstance();
            if (feeder != null && feeder.getPrimaryVideoFeed() != null)
                feeder.getPrimaryVideoFeed().removeVideoDataListener(mReceivedVideoDataListener);
        }
        pluginManager.stop();
        DJICodecManager codec = mCodecManager;
        mCodecManager = null;
        if (codec != null) {
            codec.cleanSurface();
            codec.destroyCodec();
        }
        if (mediaFileList != null) {
            mediaFileList.clear();
        }

        if (mIsBound) {
            // Detach our existing connection.
            unbindService(mConnection);
            mIsBound = false;
        }

        super.onDestroy();
    }

    @Override
    public void onMapReady(KeyFreeMap googleMap) {

        Log.d(TAG, "onMapReady()");

        if (aMap == null) {
            aMap = googleMap;
            LinearLayout map_layout = findViewById(R.id.map_view);
            map_layout.setClickable(true);
            map_layout.setOnClickListener((map) -> {
                LayoutParams map_para = map_layout.getLayoutParams();
                map_layout.setZ(0.f);
                map_para.height = LayoutParams.WRAP_CONTENT;
                map_para.width = LayoutParams.WRAP_CONTENT;
                map_layout.setLayoutParams(map_para);
            });
        }
        LatLng marker = new LatLng(m_host_lat, m_host_lon);
        aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(marker, 14F));

        updateDroneLocation();
    }

    private void markWaypoint(LatLng point, boolean keep) {
        //Create MarkerOptions object
        MarkerOptions markerOptions = new MarkerOptions();
        markerOptions.position(point);
        markerOptions.icon(BitmapDescriptorFactory.waypointPin());

        if(keep) {
            if(m_line.size() == 0){ m_lastPos = new LatLng(mModel.get_current_lat(), mModel.get_current_lat()); }
            m_line.add(aMap.addPolyline(new PolylineOptions()
                    .add(m_lastPos, point)
                    .width(5)
                    .color(Color.RED)));

            m_lastPos = point;

        }else{
            for( Polyline line : m_line){
                line.remove();
            }
            m_line.clear();
        }

        if (gotoMarker != null && keep == false) {
            gotoMarker.remove();
        }
        gotoMarker = aMap.addMarker(markerOptions);
    }

    // Update the drone location based on states from MCU.
    private void updateDroneLocation() {

        // We initialize the default map location to the same as the default SIM location...
        if (aMap != null) {

            // Add GCS Location to map...
            if (checkGpsCoordination(m_host_lat, m_host_lon)) {

                final MarkerOptions GCS_markerOptions = new MarkerOptions();
                GCS_markerOptions.position(new LatLng(m_host_lat, m_host_lon));
                BitmapDrawable bitmapdraw = (BitmapDrawable)getResources().getDrawable(R.drawable.pilot, null);
                Bitmap smallMarker;

                switch (focusedView) {
                    case Map: {
                        smallMarker = Bitmap.createScaledBitmap(bitmapdraw.getBitmap(), 64, 64, false);
                        break;
                    }
                    case VideoFeed:
                    default: {
                        smallMarker = Bitmap.createScaledBitmap(bitmapdraw.getBitmap(), 32, 32, false);
                        break;
                    }
                }

                GCS_markerOptions.icon(BitmapDescriptorFactory.fromBitmap(smallMarker));

                runOnUiThread(() -> {
                    if (gcsMarker != null) { gcsMarker.remove(); }
                    gcsMarker = aMap.addMarker(GCS_markerOptions);
//                aMap.moveCamera(CameraUpdateFactory.newLatLng(pos));
                });

            }

            // Find/define GCS Host location...
            LatLng pos;
            if (checkGpsCoordination(droneLocationLat, droneLocationLng)) {
                pos = new LatLng(droneLocationLat, droneLocationLng);
            } else {
                LocationCoordinate2D loc = mModel.getSimPos2D();
                if(checkGpsCoordination(loc.getLatitude(),loc.getLongitude())) {
                    pos = new LatLng(loc.getLatitude(), loc.getLongitude());
                }
                else{
                    pos = new LatLng(62,12);
                }
            }
            // Add Drone location to map...
            final MarkerOptions markerOptions = new MarkerOptions();
            markerOptions.position(pos);
            BitmapDrawable bitmapdraw = (BitmapDrawable)getResources().getDrawable(R.drawable.drone_img, null);
            Bitmap smallMarker;

            switch (focusedView) {
                case Map: {
                    smallMarker = Bitmap.createScaledBitmap(bitmapdraw.getBitmap(), 64, 64, false);
                    break;
                }
                case VideoFeed:
                default: {
                    smallMarker = Bitmap.createScaledBitmap(bitmapdraw.getBitmap(), 32, 32, false);
                    break;
                }
            }
            markerOptions.icon(BitmapDescriptorFactory.fromBitmap(smallMarker));

            runOnUiThread(() -> {
                if (droneMarker != null) { droneMarker.remove(); }
                if (checkGpsCoordination(pos.latitude, pos.longitude)) {
                    droneMarker = aMap.addMarker(markerOptions);
                    aMap.moveCamera(CameraUpdateFactory.newLatLng(pos));
                }
            });
        }
    }

    /*---------- GCS Location changed... ------------- */
    private class MyLocationListener implements LocationListener {

        @Override
        public void onLocationChanged(Location loc) {

            m_host_lat = loc.getLatitude();
            m_host_lon = loc.getLongitude();
            updateDroneLocation();

            /*------- To get city name from coordinates -------- */
/*
            String cityName = null;
            Geocoder gcd = new Geocoder(getBaseContext(), Locale.getDefault());
            List<Address> addresses;
            try {
                addresses = gcd.getFromLocation(loc.getLatitude(),
                        loc.getLongitude(), 1);
                if (addresses.size() > 0) {
                    System.out.println(addresses.get(0).getLocality());
                    cityName = addresses.get(0).getLocality();
                }
            }
            catch (IOException e) {
                e.printStackTrace();
            }
            Log.d(TAG, m_host_lat + "\n" + m_host_lon + "\n\nMy Current City is: "+ cityName);
            */
        }

        @Override
        public void onProviderDisabled(String provider) {}

        @Override
        public void onProviderEnabled(String provider) {}

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {}
    }

    private void requestDroneLocation() {
        if (mModel.mFlightController != null) {
            mModel.mFlightController.setStateCallback(djiFlightControllerCurrentState -> {
                BandFlightPanel panel=bandFlight;
                if (panel!=null) panel.telemetry(djiFlightControllerCurrentState);
                LocationCoordinate3D loc = djiFlightControllerCurrentState.getAircraftLocation();
                if (loc==null) return;
                droneLocationLat = loc.getLatitude();
                droneLocationLng = loc.getLongitude();

                if (checkGpsCoordination(droneLocationLat, droneLocationLng)) {
                    // If we got no data from GCS then use the initial Drone location
                    if (m_host_lat == -500 && m_host_lon == -500) {
                        m_host_lat = droneLocationLat;
                        m_host_lon = droneLocationLng + 0.00005;
                    }
                    updateDroneLocation();
                }
            });
        }
    }

    public static boolean checkGpsCoordination(double latitude, double longitude) {
        return (latitude > -90 && latitude < 90 && longitude > -180 && longitude < 180) && (latitude != 0f && longitude != 0f);
    }

    public static BaseProduct createDummyProduct() {
        return DummyProduct.getProductInstance();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Log.e(TAG, "onCreate()");
        super.onCreate(savedInstanceState);

        // Hide top bar
        Objects.requireNonNull(getSupportActionBar()).hide();

        // Force Landscape
        this.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

        // Hide title
        //requestWindowFeature(Window.FEATURE_NO_TITLE); // for hiding title

        // Make fullscreen
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        PreferenceManager.setDefaultValues(this, R.xml.preferences, false);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        sharedPreferences = prefs;
        if (savedInstanceState != null) navState = savedInstanceState.getInt("navigation_state");

        LinearLayout waiting = new LinearLayout(this);
        waiting.setOrientation(LinearLayout.VERTICAL);
        waiting.setGravity(Gravity.CENTER);
        TextView message = new TextView(this);
        message.setText("Drone · Waiting for DJI flight controller");
        Button back = new Button(this);
        back.setText("Back to connection menu");
        back.setOnClickListener(v -> { DebugJournal.event("Drone screen exit · user selected Back"); finish(); });
        waiting.addView(message);
        waiting.addView(back);
        setContentView(waiting);
        DebugJournal.event("Drone screen opened · waiting for DJI · pid="+android.os.Process.myPid());
        if (RDApplication.getProductOrDummy()==null) {
            try {
                int port=Integer.parseInt(Objects.requireNonNull(prefs.getString("pref_external_video","0")));
                if (port>1000 && port<=65535) startVideoLoop(port);
            } catch (NumberFormatException ignored) { DebugJournal.event("Drone external video port invalid"); }
        }
    }

    private void tryOpenFlightScreen() {
        if (activityDestroyed || isFinishing() || !screenResumed || flightScreenReady) return;
        BaseProduct product = RDApplication.getProductOrDummy();
        if (product instanceof Aircraft && product.isConnected() && product.getModel()!=null
                && ((Aircraft) product).getFlightController()!=null) {
            DroneModel candidate = new DroneModel(this, (Aircraft) product, RDApplication.getSim());
            if (candidate.mFlightController != null) {
                mProduct = product;
                mProductModel = product.getModel();
                mModel = candidate;
                openFlightScreen();
                return;
            }
        }
        connectionHandler.postDelayed(startupRetry, 1000);
    }

    private void openFlightScreen() {
        setContentView(R.layout.activity_gui);
        flightScreenReady = true;
        DebugJournal.event("Drone screen ready · flight controller present");
        mModel.setSystemId(Integer.parseInt(Objects.requireNonNull(prefs.getString("pref_drone_id", "1"))));

        mMavlinkReceiver = new MAVLinkReceiver(this, mModel);
        loadMockParamFile();

        mDJIHandler = new Handler(Looper.getMainLooper());
        mUIHandler = new Handler(Looper.getMainLooper());
        mUIHandler.postDelayed(RunnableUpdateUI, 1000);

        Intent aoaIntent = getIntent();
        if (aoaIntent != null) {
            String action = aoaIntent.getAction();
            // assert action != null;
            if (action == (UsbManager.ACTION_USB_ACCESSORY_ATTACHED)) {
                Intent attachedIntent = new Intent();

                attachedIntent.setAction(DJISDKManager.USB_ACCESSORY_ATTACHED);
                sendBroadcast(attachedIntent);
            }
        }

        videostreamPreviewTtView = findViewById(R.id.livestream_preview_ttv);

        deleteApplicationDirectory();
        initLogs();
        initLocationManager();
        initVideoService();

        KeyFreeMapFragment mapFragment = (KeyFreeMapFragment) getSupportFragmentManager().findFragmentById(R.id.map);
        mapFragment.getMapAsync(this);

        requestDroneLocation();

        // SafeMode button
        mBtnSafety = findViewById(R.id.btn_safety);
        mBtnSafety.setOnClickListener(v -> {
            setSafeMode(!stat, true);
            NotificationHandler.notifySnackbar(findViewById(R.id.snack),
                    stat ? R.string.safety_on : R.string.safety_off, LENGTH_LONG);
        });

        // Takeoff button
        Button mBtnTakeoff = findViewById(R.id.btn_takeoff);
        mBtnTakeoff.setOnClickListener(v -> {
            if (bandFlight!=null) bandFlight.disable("Takeoff control selected");
            if (!bandControlsAircraft()) mModel.doTakeOff(5, false);
        });

        // RTH button
        Button mBtnRTH = findViewById(R.id.btn_rth);
        //mBtnRTH.setOnClickListener(v -> mModel.doGomeHome());
        mBtnRTH.setOnClickListener(v -> {
            if (bandFlight!=null) bandFlight.afterRelease(mModel::doReturnToLaunch);
            else mModel.doReturnToLaunch();
        });

        pluginManager.start();

        boolean testMode = RDApplication.isTestMode;
        // tryOpenFlightScreen has already required a connected aircraft with a flight controller.
        boolean bandScreen = !testMode && !RDApplication.getSim();
        // Preserve the established Mini 2 startup flow. Other aircraft start locked,
        // and opening the local band lock does not authorize legacy/GCS flight commands.
        boolean mini2Startup = bandScreen && mProductModel == Model.DJI_MINI_2;
        setSafeMode(BandStartupAction.initialSafetyLocked(mini2Startup, testMode), !mini2Startup);
        if (testMode) {
            mModel.mMotorsArmed = true;
        }
        if (bandScreen) {
            findViewById(R.id.band_flight_panel).setVisibility(View.VISIBLE);
            bandFlight=new BandFlightPanel(this,findViewById(R.id.band_flight_toggle),findViewById(R.id.band_flight_status),findViewById(R.id.band_takeoff_arm));
        }
        DJISDKManager.getInstance().registerApp(this, mDJISDKManagerCallback);
        onDroneConnected();
        notifyStatusChange();
        resumeFlightScreen();
    }

    private void setSafeMode(boolean enabled, boolean updateLegacySafety) {
        stat=enabled;
        if (updateLegacySafety || enabled) mModel.setSafetyEnabled(enabled);
        mBtnSafety.setBackground(getResources().getDrawable(enabled
                ? R.drawable.ic_lock_outline_secondary_24dp : R.drawable.ic_lock_open_black_24dp, null));
        findViewById(R.id.btn_takeoff).setVisibility(mModel.isSafetyEnabled() ? View.INVISIBLE : View.VISIBLE);
        if (bandFlight!=null) bandFlight.safetyChanged(enabled);
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {

        super.onNewIntent(intent);

        String action = intent.getAction();
        if (UsbManager.ACTION_USB_ACCESSORY_ATTACHED.equals(action)) {
            Intent attachedIntent = new Intent();
            attachedIntent.setAction(DJISDKManager.USB_ACCESSORY_ATTACHED);
            sendBroadcast(attachedIntent);
        }
    }

    private void notifyStatusChange() {
        mDJIHandler.removeCallbacks(djiUpdateRunnable);
        mDJIHandler.postDelayed(djiUpdateRunnable, 500);

        if (mProduct != null && mProduct.isConnected() && mProduct.getModel() != null) {
            logMessageDJI(mProduct.getModel().name() + " Connected ");
        } else {
            logMessageDJI("Disconnected");
            Log.e(TAG, "Video out 2: ");
        }

        // Set callback for receiving the raw H264 video data from the camera
        mReceivedVideoDataListener = (videoBuffer, size) -> {
            int parserMode;
            if (activityDestroyed) return;
            if (m_videoMode == 2) {
                parserMode = 0;

                DJICodecManager codec = mCodecManager;
                if (codec != null) {
                    codec.sendDataToDecoder(videoBuffer, size);
                    // Packet length is not video resolution. Keep at most one fit update queued.
                    if (videoFitQueued.compareAndSet(false,true)) connectionHandler.postDelayed(videoFit,250);
                }

            } else {
                parserMode = 1;
            }

            // Send the raw DJI H264 data to the JNI ffmpeg decoder --> NAL splitter --> RtpSocket
            if (mExternalVideoOut == true) {
                NativeHelper.getInstance().parse(videoBuffer, size, parserMode);
            }
        };

        if (mProduct == null || !mProduct.isConnected() || mProduct.getModel()==null) {
            mModel.m_camera = null;

        } else {
            m_videoMode = getVideoMode(mProduct.getModel());

            if (!mProduct.getModel().equals(Model.UNKNOWN_AIRCRAFT)) {
                if (mModel.m_camera != null) {
                    mModel.m_camera.setMode(SettingsDefinitions.CameraMode.SHOOT_PHOTO, djiError -> {
                        if (djiError != null) {
                            Log.e(TAG, "can't change mode of camera, error: " + djiError.getDescription());
                            logMessageDJI("can't change mode of camera, error: " + djiError.getDescription());
                        }
                    });
                    if (mProduct.getModel().equals(Model.MAVIC_AIR_2)){
                        mProduct.getCamera()
                                .setFlatMode(SettingsDefinitions.FlatCameraMode.PHOTO_SINGLE, djiError -> {
                                    if (djiError != null) {
                                        Log.e(TAG, "can't change mode of camera, error: " + djiError.getDescription());
                                        logMessageDJI("can't change mode of camera, error: " + djiError.getDescription());
                                    }
                                });
                    }
                    else {
                        mModel.m_camera.setMode(SettingsDefinitions.CameraMode.SHOOT_PHOTO, djiError -> {
                            if (djiError != null) {
                                Log.e(TAG, "can't change mode of camera, error: " + djiError.getDescription());
                                logMessageDJI("can't change mode of camera, error: " + djiError.getDescription());
                            }
                            else{
                                logMessageDJI("Camera Mode set OK...");
                            }
                        });
                    }
                }

                // When calibration is needed or the fetch key frame is required by SDK, should use the provideTranscodedVideoFeed
                // to receive the transcoded video feed from main camera.
                if (mIsTranscodedVideoFeedNeeded) {
                    if (standardVideoFeeder == null) {
                        standardVideoFeeder = VideoFeeder.getInstance().provideTranscodedVideoFeed();
                    }
                    if (mExternalVideoOut) {
                        for (VideoFeeder.VideoDataListener listener : standardVideoFeeder.getListeners()) {
                            standardVideoFeeder.removeVideoDataListener(listener);
                        }
                        standardVideoFeeder.addVideoDataListener(mReceivedVideoDataListener);
                        logMessageDJI("Transcode Video !!!!!!!");
                    }

                } else {
                    final VideoFeeder.VideoFeed videoFeeder = VideoFeeder.getInstance().getPrimaryVideoFeed();
                    if (mExternalVideoOut && videoFeeder != null) {
                        for (VideoFeeder.VideoDataListener listener : videoFeeder.getListeners()) {
                            videoFeeder.removeVideoDataListener(listener);
                        }
                        videoFeeder.addVideoDataListener(mReceivedVideoDataListener);
                        logMessageDJI("Do NOT Transcode Video !!!!!!!");
                    }
                }
            }
        }
    }

    private int getVideoMode(Model model) {
        switch (model) {
            case UNKNOWN_HANDHELD:
            case UNKNOWN_AIRCRAFT:
            case PHANTOM_3_STANDARD:
            case PHANTOM_3_ADVANCED:
            case PHANTOM_3_PROFESSIONAL:
            case Phantom_3_4K:
            case PHANTOM_4:         // https://github.com/The1only/rosettadrone/issues/61
            case MAVIC_MINI:        // Confirmed
            case DJI_MINI_SE:       // Confirmed
            case DJI_MINI_2:
            case DJI_AIR_2S:        // To be confirmed
            case MAVIC_PRO:
            case INSPIRE_1:
            case Spark:
            case MAVIC_AIR_2:       // Confirmed. https://github.com/The1only/rosettadrone/issues/108
            case INSPIRE_1_PRO:
            case INSPIRE_1_RAW:     // Confirmed
            case MAVIC_AIR:         // Confirmed
                return 2;

            case MAVIC_2_PRO:       // Confirmed
            case MAVIC_2_ZOOM:      // Confirmed
            case MATRICE_210_RTK_V2:    // Confirmed
                return 1;
        }
        return 1;
    }

    private void fitPreviewFromVideo() {
        videoFitQueued.set(false);
        if (activityDestroyed || !screenResumed || !videostreamPreviewTtView.isAvailable()) return;
        fitPreview(videostreamPreviewTtView.getWidth(),videostreamPreviewTtView.getHeight(),false);
    }

    private void fitPreview(int width, int height, boolean force) {
        DJICodecManager codec = mCodecManager;
        if (codec==null || width<=0 || height<=0) return;
        int videoWidth=codec.getVideoWidth(), videoHeight=codec.getVideoHeight();
        if (videoWidth<=0 || videoHeight<=0) return;
        if (!force && videoWidth==shownVideoWidth && videoHeight==shownVideoHeight) return;
        shownVideoWidth=videoWidth;
        shownVideoHeight=videoHeight;
        double aspect=(double)videoHeight/videoWidth;
        int contentWidth=Math.min(width,(int)(height/aspect));
        int contentHeight=Math.min(height,(int)(width*aspect));
        Matrix transform=new Matrix();
        transform.setScale((float)contentWidth/width,(float)contentHeight/height);
        transform.postTranslate((width-contentWidth)/2f,(height-contentHeight)/2f);
        videostreamPreviewTtView.setTransform(transform);
    }

    /**
     * Init a fake texture view to for the codec manager, so that the video raw data can be received
     * by the camera needed to get video to the UDP handler...
     */
    private TextureView.SurfaceTextureListener mSurfaceTextureListener = new TextureView.SurfaceTextureListener() {
        @Override
        public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
            if (mCodecManager == null) {
                mCodecManager = new DJICodecManager(getApplicationContext(), surface, width, height);
                pluginManager.onVideoChange();
            }

            Log.d(TAG, "real onSurfaceTextureAvailable: width " + width + " height " + height);

            onSurfaceTextureSizeChanged(surface, width, height);
        }

        @Override
        public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
            if (mCodecManager==null || width<=0 || height<=0) return;
            fitPreview(width,height,true);
            if (useOutputSurface) {
                mCodecManager.changeOutputSurface(surface);
                mCodecManager.onSurfaceSizeChanged(width, height, 0);
            }
        }

        @Override
        public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
            Log.e(TAG, "onSurfaceTextureDestroyed");
            if (mCodecManager != null) {
                mCodecManager.cleanSurface();
            }
            return false;
        }

        @Override
        public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        }
    };

    //---------------------------------------------------------------------------------------
    //---------------------------------------------------------------------------------------

    private DJISDKManager.SDKManagerCallback mDJISDKManagerCallback = new DJISDKManager.SDKManagerCallback() {

        @Override
        public void onDatabaseDownloadProgress(long x, long y) {}

        @Override
        public void onInitProcess(DJISDKInitEvent a, int x) {}

        @Override
        public void onProductDisconnect() { postDjiUpdate(true); }

        @Override
        public void onProductConnect(BaseProduct product) { postDjiUpdate(false); }

        @Override
        public void onProductChanged(BaseProduct product) { postDjiUpdate(false); }

        @Override
        public void onComponentChange(BaseProduct.ComponentKey key, BaseComponent oldComponent, BaseComponent newComponent) {
            if (newComponent != null) newComponent.setComponentListener(connected -> postDjiUpdate(false));
            postDjiUpdate(false);
        }

        @Override
        public void onRegister(DJIError error) {
            Log.d(TAG, error == null ? "success" : error.getDescription());
            if (error == DJISDKError.REGISTRATION_SUCCESS) {
                DJISDKManager.getInstance().startConnectionToProduct();
                Handler handler = new Handler(Looper.getMainLooper());
                handler.post(() -> logMessageDJI("DJI SDK registered"));
            } else {
                Handler handler = new Handler(Looper.getMainLooper());
                handler.post(() -> logMessageDJI("DJI SDK registration failed"));
            }
            if (error != null) {
                Log.e(TAG, error.toString());
            }
        }
    };

    //---------------------------------------------------------------------------------------
    //---------------------------------------------------------------------------------------
    //endregion

    private void initLogs() {
        FragmentManager fragmentManager = getSupportFragmentManager();

        //Adapters in order: DJI, Outbound to GCS, Inbound to GCS
        logDJI = new LogFragment();
        logOutbound = new LogFragment();
        logInbound = new LogFragment();

        FragmentTransaction fragmentTransaction = fragmentManager.beginTransaction();
        fragmentTransaction.add(R.id.fragment_container, logDJI);
        fragmentTransaction.add(R.id.fragment_container, logOutbound);
        fragmentTransaction.add(R.id.fragment_container, logInbound);

//        Log.d(TAG, "initLOGS navState : " + navState);
        switch (navState) {
            case R.id.action_gcs_up:
                fragmentTransaction.hide(logDJI);
                fragmentTransaction.hide(logInbound);
                break;
            case R.id.action_gcs_down:
                fragmentTransaction.hide(logDJI);
                fragmentTransaction.hide(logOutbound);
                break;
            default:
                fragmentTransaction.hide(logOutbound);
                fragmentTransaction.hide(logInbound);
                break;
        }
        fragmentTransaction.commit();
    }

    private void downloadLogs() {
        BufferedWriter bufferedWriter = null;

        try {
            final int BUF_LEN = 2048;
            byte[] buffer = new byte[BUF_LEN];

            String zipName = "RD_LOG_" + DateFormat.format("yyyy-MM-dd-hh:mm:ss", new Date());
            String[] fileNames = {"DJI_LOG", "OUTBOUND_LOG", "INBOUND_LOG"};

            File directory = new File(Environment.getExternalStorageDirectory().getPath()
                    + File.separator + "RosettaDrone");
            File dataFile = new File(directory, zipName);

            if (!directory.exists()) {
                directory.mkdir();
            }

            ArrayList<File> files = new ArrayList<>(fileNames.length);
            for (String fileName : fileNames) {
                files.add(new File(directory, fileName));
            }

            try {
                for (File file : files) {
                    bufferedWriter = new BufferedWriter(new FileWriter(file, false));
                    if (file.getName().equals("DJI_LOG")) {
                        bufferedWriter.write(logDJI.getLogText());
                    } else if (file.getName().equals("OUTBOUND_LOG")) {
                        bufferedWriter.write(logOutbound.getLogText());
                    } else {
                        bufferedWriter.write(logInbound.getLogText());
                    }
                    bufferedWriter.flush();
                }
            } finally {
                try {
                    if (bufferedWriter != null) {
                        bufferedWriter.close();
                    }
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }

            BufferedInputStream origin;
            FileOutputStream dest = new FileOutputStream(dataFile);
            ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(dest));

            for (int i = 0; i < files.size(); i++) {
                Log.v("Compress", "Adding: " + files.get(i));
                FileInputStream fi = new FileInputStream(files.get(i));
                origin = new BufferedInputStream(fi, BUF_LEN);
                ZipEntry entry;
                if (i == 0) {
                    entry = new ZipEntry("DJI_LOG");
                } else if (i == 1) {
                    entry = new ZipEntry("OUTBOUND_LOG");
                } else {
                    entry = new ZipEntry("INBOUND_LOG");
                }
                out.putNextEntry(entry);
                int count;
                while ((count = origin.read(buffer, 0, BUF_LEN)) != -1) {
                    out.write(buffer, 0, count);
                }
                origin.close();
                files.get(i).delete();
            }
            out.finish();
            out.close();

        } catch (IOException e) {
            Log.e(TAG, "ERROR ZIPPING LOGS", e);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
    }

    private void deleteApplicationDirectory() {
        Log.d("RosettaDrone", "deleteApplicationDirectory()");
        try {
            PackageInfo p = getPackageManager().getPackageInfo(getPackageName(), 0);
            String s = p.applicationInfo.dataDir;
            Log.d(TAG, s);
            File dir = new File(s);
            if (dir.isDirectory()) {
                Log.d("RosettaDrone", "yes, is directory");
                String[] children = dir.list();
                for (String child : children) {
                    new File(dir, child).delete();
                }
            }
        } catch (PackageManager.NameNotFoundException e) {
            Log.d(TAG, "exception", e);
        }
        //File dir = new File(Environment.getExternalStorageDirectory()+"DJI/sq.rogue.rosettadrone");
    }

    /**
     * Called when we start GCSAsyncTask which is used for comms. If we're opening a comms channel
     * we assume we also need to start the Video Service as well.
     *
     * @param reqCode Identifier for who sent the request
     * @param resCode Result sent by the child we are starting
     * @param data    Extra data we attached to the returned intent
     */
    @Override
    protected void onActivityResult(int reqCode, int resCode, Intent data) {
//        Log.d(TAG, "onActivityResult");
        super.onActivityResult(reqCode, resCode, data);
        if (reqCode == RESULT_SETTINGS && mGCSCommunicator != null && FLAG_PREFS_CHANGED) {
            if (FLAG_TELEMETRY_ADDRESS_CHANGED) {
                mGCSCommunicator.renewDatalinks();
                if (mExternalVideoOut == false) {
                    if (!prefs.getBoolean("pref_separate_gcs", false)) {
                        sendRestartVideoService();
                    }
                }
//                FLAG_TELEMETRY_ADDRESS_CHANGED = false;
            }
            if (mExternalVideoOut == false) {
                if (FLAG_VIDEO_ADDRESS_CHANGED) {
                    sendRestartVideoService();
                    FLAG_VIDEO_ADDRESS_CHANGED = false;
                }
            } else {
                sendDroneDisconnected();
                FLAG_VIDEO_ADDRESS_CHANGED = false;
            }
            setDroneParameters();
            FLAG_PREFS_CHANGED = false;
        }
    }

    public void showPopup(View v) {
        PopupMenu popup = new PopupMenu(this, v);
        MenuInflater inflater = popup.getMenuInflater();
        inflater.inflate(R.menu.toolbar_menu, popup.getMenu());
        logMessageDJI("Config Click...");
        popup.show();
    }

    public boolean onMenuItemClick(MenuItem item) {
        switch (item.getItemId()) {
            case R.id.action_clear_logs:
                onClickClearLogs();
                break;
            case R.id.action_download_logs:
                onClickDownloadLogs();
                break;
            case R.id.action_settings:
                onClickSettings();
                break;
            case R.id.action_waypoint2:
                onClickWaypoint1();
                break;
            case R.id.action_waypoint1:
                onClickWaypoint2();
                break;
            case R.id.action_gui:
                onClickGUI();
                break;
            default:
                return this.pluginManager.onMenuItemClick(item.getItemId());
        }
        return true;
    }

    public void onSmallMapClick(View v) {
        LinearLayout map_layout = findViewById(R.id.map_view);
        FrameLayout video_layout = findViewById(R.id.fragment_container);

        ViewGroup focusedLayout;
        ViewGroup previewLayout;
        switch (focusedView) {
            case Map: {
                focusedLayout = map_layout;
                previewLayout = video_layout;
                focusedView = FocusedView.VideoFeed;
                break;
            }
            case VideoFeed:
            default: {
                focusedLayout = video_layout;
                previewLayout = map_layout;
                focusedView = FocusedView.Map;
                break;
            }
        }

        logMessageDJI("Swap the map and the video feed...");

        int previewWidth = previewLayout.getWidth();
        int previewHeight = previewLayout.getHeight();

        LayoutParams focusedLayoutParams = focusedLayout.getLayoutParams();
        focusedLayoutParams.width = previewWidth;
        focusedLayoutParams.height = previewHeight;
        focusedLayout.setLayoutParams(focusedLayoutParams);
        focusedLayout.setZ(100.f);

        LayoutParams previewLayoutParams = previewLayout.getLayoutParams();
        previewLayoutParams.height = LayoutParams.WRAP_CONTENT;
        previewLayoutParams.width = LayoutParams.WRAP_CONTENT;
        previewLayout.setLayoutParams(previewLayoutParams);
        previewLayout.setZ(0.f);

        v.setZ(101.f);
        //updateDroneLocation();
    }

    // Hmm is this ever called...
    @Override
    public boolean onContextItemSelected(MenuItem item) {
        logMessageDJI("Config ..." + item);
        switch (item.getItemId()) {
            case R.id.action_clear_logs:
                onClickClearLogs();
                break;
            case R.id.action_download_logs:
                onClickDownloadLogs();
                break;
            case R.id.action_settings:
                onClickSettings();
                break;
            case R.id.action_waypoint2:
                onClickWaypoint1();
                break;
            case R.id.action_waypoint1:
                onClickWaypoint2();
                break;
            case R.id.action_gui:
                onClickGUI();
                break;
            default:
                return super.onContextItemSelected(item);
        }
        return true;
    }

    private void onClickSettings() {
        Intent intent = new Intent(MainActivity.this, SettingsActivity.class);
        startActivityForResult(intent, RESULT_SETTINGS);
    }

    private void onClickWaypoint1() {
        Intent intent = new Intent(MainActivity.this, Waypoint1Activity.class);
        startActivityForResult(intent, RESULT_HELP);
    }

    private void onClickWaypoint2() {
        Intent intent = new Intent(MainActivity.this, Waypoint2Activity.class);
        startActivityForResult(intent, RESULT_HELP);
    }


    private void onClickGUI() {
        if (!gui_enabled) {
            gui_enabled = true;
            logDJI.clearLogText();
            logOutbound.clearLogText();
            logInbound.clearLogText();
        } else {
            gui_enabled = false;
        }
    }

    private void onClickClearLogs() {
        logDJI.clearLogText();
        logOutbound.clearLogText();
        logInbound.clearLogText();
    }

    private void onClickDownloadLogs() {
        downloadLogs();
    }

    private void postDjiUpdate(boolean disconnect) {
        connectionHandler.post(() -> {
            if (activityDestroyed || isFinishing() || !flightScreenReady) return;
            if (disconnect || (!RDApplication.isTestMode &&
                    (RDApplication.getProductOrDummy()!=mProduct || !mProduct.isConnected()))) {
                onDroneDisconnected();
                // Do not re-enable control or bind a different controller to this screen.
                return;
            }
            onDroneConnected();
            notifyStatusChange();
        });
    }

    private void onDroneConnected() {
        if (activityDestroyed || isFinishing() || !screenResumed || aircraftSetup || connectionRetryPending) return;
        connectionAttempts=0;
        tryAircraftSetup();
    }

    private void tryAircraftSetup() {
        connectionRetryPending=false;
        if (activityDestroyed || isFinishing() || !screenResumed || aircraftSetup) return;
        BaseProduct current=RDApplication.getProductOrDummy();
        if (current!=mProduct || !(current instanceof Aircraft) || !current.isConnected()) return;
        Aircraft aircraft=(Aircraft)current;
        if (aircraft.getFlightController()!=mModel.mFlightController || aircraft.getModel()==null
                || aircraft.getBattery()==null || !mModel.setDjiAircraft(aircraft)) {
            if (++connectionAttempts==1) DebugJournal.event("Drone DJI setup · waiting for aircraft components");
            connectionRetryPending=true;
            connectionHandler.postDelayed(connectionRetry,connectionAttempts<5 ? 1000 : 3000);
            if (connectionAttempts==5) {
                logMessageDJI("DJI components not ready · still waiting");
                DebugJournal.event("Drone DJI setup · still waiting; screen stays open");
            }
            return;
        }
        aircraftSetup=true;
        if (!mModel.loadParamsFromDJI()) DebugJournal.event("Drone DJI parameters unavailable · no blocking retry");
        mGCSCommunicator=new GCSCommunicatorAsyncTask(this);
        mGCSCommunicator.execute();
        sendDroneConnected();
        DebugJournal.event("Drone DJI setup · ready");
        ImageView icon=findViewById(R.id.dji_conn);
        icon.setBackgroundResource(R.drawable.ic_baseline_connected_24px);
    }

    private void onDroneDisconnected() {
        connectionHandler.removeCallbacks(connectionRetry);
        connectionRetryPending=false;
        aircraftSetup=false;
        if (bandFlight!=null) bandFlight.disable("Aircraft disconnected");
        ImageView icon=findViewById(R.id.dji_conn);
        icon.setBackgroundResource(R.drawable.ic_outline_disconnected_24px);
        logMessageDJI("Drone disconnected · screen stays open");
        DebugJournal.event("Drone DJI disconnected · screen stays open");
        closeGCSCommunicator();
        sendDroneDisconnected();
    }

    private void closeGCSCommunicator() {
        if (mGCSCommunicator != null) {
            mGCSCommunicator.cancel(true);
            mGCSCommunicator = null;
        }
    }

    private void loadMockParamFile() {
        mModel.getParams().clear();
        try {
            AssetManager am = getAssets();
            InputStream is = am.open("DJIMock.txt");
            InputStreamReader inputStreamReader = new InputStreamReader(is);
            BufferedReader br = new BufferedReader(inputStreamReader);

            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("#"))
                    continue;
                String[] paramData = line.split("\t");
                String paramName = paramData[2];
                float paramValue = Float.parseFloat(paramData[3]);
                short paramType = Short.parseShort(paramData[4]);

                mModel.getParams().add(new MAVParam(paramName, paramValue, paramType));
            }
        } catch (IOException e) {
            Log.d(TAG, "exception", e);
        }
    }

    public void logMessageToGCS(String msg) {
        if (prefs.getBoolean("pref_log_mavlink", false))
            mNewOutbound += "\n" + msg;
    }

    //region Interface to VideoService
    //---------------------------------------------------------------------------------------
    public void logMessageFromGCS(String msg) {
        if (prefs.getBoolean("pref_log_mavlink", false))
            mNewInbound += "\n" + msg;
    }

    public void logMessageDJI(String msg) {
        Log.d(TAG, msg);
        if (mNewDJI.length() > 1000)
            mNewDJI = mNewDJI.substring(500, 1000);

        mNewDJI += "\n" + msg;
    }

    private void sendRestartVideoService() {
        String videoIP = getVideoIP();
        int videoPort = Integer.parseInt(Objects.requireNonNull(prefs.getString("pref_video_port", "5600")));
        logMessageDJI("Restarting Video link to " + videoIP + ":" + videoPort);
    }

    private void sendDroneConnected() {
        String videoIP = getVideoIP();

        int videoPort = Integer.parseInt(Objects.requireNonNull(prefs.getString("pref_video_port", "5600")));

        // Going to reset all the flags so everything is set.
        // Assume its a new drone.
        FLAG_DRONE_RTL_ALTITUDE_CHANGED = true;
        FLAG_DRONE_SMART_RTL_CHANGED = true;
        FLAG_DRONE_MULTI_MODE_CHANGED = true;
        FLAG_DRONE_COLLISION_AVOIDANCE_CHANGED = true;
        FLAG_DRONE_UPWARD_AVOIDANCE_CHANGED = true;
        FLAG_DRONE_LANDING_PROTECTION_CHANGED = true;
        FLAG_DRONE_LEDS_CHANGED = true;
        FLAG_DRONE_ID_CHANGED = true;
        FLAG_DRONE_FLIGHT_PATH_MODE_CHANGED = true;
        FLAG_DRONE_MAX_HEIGHT_CHANGED = true;

        setDroneParameters();

        logMessageDJI("Starting Video link to " + videoIP + ":" + videoPort);
    }

    private void sendDroneDisconnected() {
    }

    private String getVideoIP() {
        String videoIP;
        if (sharedPreferences.getBoolean("pref_separate_gcs", false)) {
            // Separate video from GCS IP
            videoIP = sharedPreferences.getString("pref_video_ip", "127.0.0.1");
        } else {
            videoIP = getGCSAddress();
        }
        return videoIP;
    }

    private void setDroneParameters() {
        logMessageDJI("setDroneParameters");

        if (FLAG_DRONE_FLIGHT_PATH_MODE_CHANGED) {
            mMavlinkReceiver.curvedFlightPath = Integer.parseInt((Objects.requireNonNull(prefs.getString("pref_drone_flight_path_mode", "2")))) == 0;
            mMavlinkReceiver.flightPathRadius = Float.parseFloat(Objects.requireNonNull(prefs.getString("pref_drone_flight_path_radius", ".2")));
        }

        if (FLAG_DRONE_ID_CHANGED) {
            mModel.setSystemId(Integer.parseInt(Objects.requireNonNull(prefs.getString("pref_drone_id", "1"))));
            FLAG_DRONE_ID_CHANGED = false;
        }

        if (FLAG_DRONE_RTL_ALTITUDE_CHANGED) {
            mModel.setRTLAltitude(Integer.parseInt(Objects.requireNonNull(prefs.getString("pref_drone_rtl_altitude", "30"))));
            FLAG_DRONE_RTL_ALTITUDE_CHANGED = false;
        }

        if (FLAG_DRONE_MAX_HEIGHT_CHANGED) {
            mModel.setMaxHeight(Integer.parseInt(Objects.requireNonNull(prefs.getString("pref_drone_max_height", "500"))));
            FLAG_DRONE_MAX_HEIGHT_CHANGED = false;
        }

        if (FLAG_DRONE_SMART_RTL_CHANGED) {
            mModel.setSmartRTLEnabled(prefs.getBoolean("pref_drone_smart_rtl", true));
            FLAG_DRONE_SMART_RTL_CHANGED = false;
        }

        if (FLAG_DRONE_MULTI_MODE_CHANGED) {
            mModel.setMultiModeEnabled(prefs.getBoolean("pref_drone_multi_mode", false));
            FLAG_DRONE_MULTI_MODE_CHANGED = false;
        }

        if (FLAG_DRONE_LEDS_CHANGED) {
            mModel.setForwardLEDsEnabled(prefs.getBoolean("pref_drone_leds", true));
            FLAG_DRONE_LEDS_CHANGED = false;
        }

        //Flight assistant modules
        if (FLAG_DRONE_COLLISION_AVOIDANCE_CHANGED) {
            mModel.setCollisionAvoidance(prefs.getBoolean("pref_drone_collision_avoidance", true));
            FLAG_DRONE_COLLISION_AVOIDANCE_CHANGED = false;
        }

        if (FLAG_DRONE_UPWARD_AVOIDANCE_CHANGED) {
            mModel.setUpwardCollisionAvoidance(prefs.getBoolean("pref_drone_upward_avoidance", true));
            FLAG_DRONE_UPWARD_AVOIDANCE_CHANGED = false;
        }

        if (FLAG_DRONE_LANDING_PROTECTION_CHANGED) {
            mModel.setLandingProtection(prefs.getBoolean("pref_drone_landing_protection", true));
            FLAG_DRONE_LANDING_PROTECTION_CHANGED = false;
        }

        pluginManager.settingsChanged();
        changedSettings.clear();
    }

    //---------------------------------------------------------------------------------------
    //endregion

    @Override
    protected void onStart() {
        super.onStart();
    }

    @Override
    public void onPointerCaptureChanged(boolean hasCapture) {
        Log.e(TAG, "onPointerCaptureChanged");
    }

    //region GCS Timer Task
    //---------------------------------------------------------------------------------------
    //---------------------------------------------------------------------------------------

    private static class GCSSenderTimerTask extends TimerTask {

        private WeakReference<MainActivity> mainActivityWeakReference;

        GCSSenderTimerTask(WeakReference<MainActivity> mainActivityWeakReference) {
            this.mainActivityWeakReference = mainActivityWeakReference;
        }

        @Override
        public void run() {
            mainActivityWeakReference.get().mModel.tick();
        }
    }

    public static class GCSCommunicatorAsyncTask extends AsyncTask<Integer, Integer, Integer> {

        private static final String TAG = GCSSenderTimerTask.class.getSimpleName();
        boolean request_renew_datalinks = false;
        private Timer timer;
        private WeakReference<MainActivity> mainActivityWeakReference;

        GCSCommunicatorAsyncTask(MainActivity mainActivity) {
            mainActivityWeakReference = new WeakReference<>(mainActivity);
        }

        void renewDatalinks() {
            request_renew_datalinks = true;
            FLAG_TELEMETRY_ADDRESS_CHANGED = false;
        }

        public class Listener extends Thread {
            private final MainActivity mainActivity;
            private final MAVLinkConnection connection;
            public boolean close = false;

            Listener(MAVLinkConnection connection, MainActivity mainActivity) {
                this.mainActivity = mainActivity;
                this.connection = connection;
            }

            @Override
            public void run() {
                while (!isCancelled()) {
                    // Listen for packets
                    try {
                        // TODO: Process request_renew_datalinks only in main Listener thread
                        if (request_renew_datalinks) {
                            request_renew_datalinks = false;
                            createTelemetrySockets(); // renew
                        }

                        if (System.currentTimeMillis() - this.mainActivity.mMavlinkReceiver.getTimestampLastGCSHeartbeat() <= this.mainActivity.GCS_TIMEOUT_mSEC) {
                            if (!this.mainActivity.shouldConnect) {
                                this.mainActivity.shouldConnect = true;
                                this.mainActivity.connectivityHasChanged = true;
                            }
                        } else {
                            // Timed out
                            if (this.mainActivity.shouldConnect) {
                                this.mainActivity.shouldConnect = false;
                                this.mainActivity.connectivityHasChanged = true;
                            }
                        }

                        if (this.mainActivity.connectivityHasChanged) {
                            if (this.mainActivity.shouldConnect) {
                                final Drawable connectedDrawable = this.mainActivity.getResources().getDrawable(R.drawable.ic_baseline_connected_24px, null);

                                this.mainActivity.runOnUiThread(() -> {
                                    ImageView imageView = this.mainActivity.findViewById(R.id.gcs_conn);
                                    imageView.setBackground(connectedDrawable);
                                    imageView.invalidate();
                                });
                            } else {
                                final Drawable disconnectedDrawable = this.mainActivity.getResources().getDrawable(R.drawable.ic_outline_disconnected_24px, null);

                                this.mainActivity.runOnUiThread(() -> {
                                    ImageView imageView = this.mainActivity.findViewById(R.id.gcs_conn);
                                    imageView.setBackground(disconnectedDrawable);
                                    imageView.invalidate();
                                });
                            }

                            this.mainActivity.connectivityHasChanged = false;
                        }

                        byte[] buf = new byte[1000];
                        DatagramPacket dp = new DatagramPacket(buf, buf.length);

                        // Listen on random src port
                        //this.mainActivity.mMavlinkReceiver.mavLinkConnections.get(0).socket.receive(dp);
                        connection.socket.receive(dp);

                        if(close) {
                            Log.i(TAG, "Listener closed");
                            return;
                        }

                        byte[] bytes = dp.getData();
                        int[] ints = new int[bytes.length];
                        for (int i = 0; i < bytes.length; i++)
                            ints[i] = bytes[i] & 0xff;

                        synchronized (this.mainActivity) { // this.mainActivity.mMavlinkParser crashes if used concurrently by two threads. TODO: Instantiate multiple parsers?
                            for (int i = 0; i < bytes.length; i++) {
                                MAVLinkPacket packet = this.mainActivity.mMavlinkParser.mavlink_parse_char(ints[i]);

                                if (packet != null) {
                                    MAVLinkMessage msg = packet.unpack();
                                    if (this.mainActivity.prefs.getBoolean("pref_log_mavlink", false))
                                        this.mainActivity.logMessageFromGCS(msg.toString());

                                    this.mainActivity.mMavlinkReceiver.process(msg);
                                }
                            }
                        }

                    } catch(SocketTimeoutException e) {
                        // Timeout
                    } catch(PortUnreachableException e) {
                        // Remote side is not receiving telemetry
                    } catch (IOException e) {
                        Log.e(TAG, "IOException: " + e.toString());
                        //logMessageDJI("IOException: " + e.toString());
                    }
                }
            }
        }

        @Override
        protected Integer doInBackground(Integer... ints2) {
            try {
                createTelemetrySockets();

                MainActivity mainActivityRef = mainActivityWeakReference.get();
                mainActivityRef.mMavlinkParser = new Parser();

                GCSSenderTimerTask gcsSender = new GCSSenderTimerTask(mainActivityWeakReference);
                timer = new Timer(true);
                timer.scheduleAtFixedRate(gcsSender, 0, 100);

                for(MAVLinkConnection mavLinkConnection : mainActivityRef.mMavlinkReceiver.mavLinkConnections) {
                    Listener listener = new Listener(mavLinkConnection, mainActivityRef);
                    mavLinkConnection.listen(listener);
                }

                for(MAVLinkConnection mavLinkConnection : mainActivityRef.mMavlinkReceiver.mavLinkConnections) {
                    mavLinkConnection.listener.join();
                }

            } catch (Exception e) {
                Log.d(TAG, "exception", e);
            } finally {
                /*
                if (mainActivityWeakReference.get().socket.isConnected()) {
                    mainActivityWeakReference.get().socket.disconnect();
                }
                */
                if (timer != null) {
                    timer.cancel();
                }
            }
            return 0;
        }

        @Override
        protected void onPostExecute(Integer integer) {
            // TODO: Not sure what to do here...
            if (mainActivityWeakReference.get() == null || mainActivityWeakReference.get().isFinishing()) return;
            mainActivityWeakReference.clear();
        }

        @Override
        protected void onCancelled(Integer result) {
            super.onCancelled();

            close();

            final Drawable disconnectedDrawable = mainActivityWeakReference.get().getResources().getDrawable(R.drawable.ic_outline_disconnected_24px, null);

            mainActivityWeakReference.get().runOnUiThread(() -> {
                ImageView imageView = mainActivityWeakReference.get().findViewById(R.id.gcs_conn);
                imageView.setBackground(disconnectedDrawable);
                imageView.invalidate();
            });
        }

        @Override
        protected void onProgressUpdate(Integer... progress) {

        }

        private void createTelemetrySockets() {
            MainActivity mainActivityRef = mainActivityWeakReference.get();
            close();

            String gcsIPString = mainActivityWeakReference.get().getGCSAddress();

            int telemIPPort = Integer.parseInt(Objects.requireNonNull(mainActivityWeakReference.get().prefs.getString("pref_telem_port", "14550")));
            mainActivityRef.mMavlinkReceiver.mavLinkConnections.add(new MAVLinkConnection(gcsIPString, telemIPPort));

            if (mainActivityRef.prefs.getBoolean("pref_secondary_telemetry_enabled", false)) {
                String secondaryIP = mainActivityRef.prefs.getString("pref_secondary_telemetry_ip", "127.0.0.1");
                int secondaryPort = Integer.parseInt(Objects.requireNonNull(mainActivityRef.prefs.getString("pref_secondary_telemetry_port", "18990")));

                mainActivityRef.mMavlinkReceiver.mavLinkConnections.add(new MAVLinkConnection(secondaryIP, secondaryPort));
            }

            if (mainActivityRef.prefs.getBoolean("pref_telemetry_3_enabled", false)) {
                String host = mainActivityRef.prefs.getString("pref_telemetry_3_host", "");
                int port = Integer.parseInt(Objects.requireNonNull(mainActivityRef.prefs.getString("pref_telemetry_3_port", "")));
                mainActivityRef.mMavlinkReceiver.mavLinkConnections.add(new MAVLinkConnection(host, port));
            }

            if (mainActivityRef.prefs.getBoolean("pref_telemetry_4_enabled", false)) {
                String host = mainActivityRef.prefs.getString("pref_telemetry_4_host", "");
                int port = Integer.parseInt(Objects.requireNonNull(mainActivityRef.prefs.getString("pref_telemetry_4_port", "")));
                mainActivityRef.mMavlinkReceiver.mavLinkConnections.add(new MAVLinkConnection(host, port));
            }
        }

        protected void close() {
            MainActivity mainActivityRef = mainActivityWeakReference.get();
            if (mainActivityRef.mModel != null) {
                for(MAVLinkConnection mavLinkConnection : mainActivityRef.mMavlinkReceiver.mavLinkConnections) {
                    Thread thread = new Thread(() -> {
                        mavLinkConnection.close();
                        mainActivityRef.mMavlinkReceiver.mavLinkConnections.remove(mavLinkConnection);
                    });
                    thread.start();
                }
            }
        }
    }

    //---------------------------------------------------------------------------------------
    // Receive alternative H.264 video data, mostly for debugging or simulation...
    private void startVideoLoop(int port) {
        new Thread(() -> {
            try (DatagramSocket socket=new DatagramSocket(port)) {
                externalVideoSocket=socket;
                byte[] data=new byte[64*1024];
                while (!activityDestroyed) {
                    DatagramPacket packet=new DatagramPacket(data,data.length);
                    socket.receive(packet);
                    if (activityDestroyed) break;
                    DJICodecManager codec=mCodecManager;
                    if (codec!=null) {
                        codec.sendDataToDecoder(data,packet.getLength());
                        NativeHelper.getInstance().parse(data,packet.getLength(),0);
                        if (videoFitQueued.compareAndSet(false,true)) connectionHandler.postDelayed(videoFit,250);
                    }
                }
            } catch (IOException | RuntimeException e) {
                if (!activityDestroyed) Log.e("UDP","External video failed",e);
            } finally { externalVideoSocket=null; }
        },"Rosetta-UDP-video").start();
    }
    // --------------------------------------------------------------------------------------------
    // To be moved later for better structure....
    private boolean isTranscodedVideoFeedNeeded() {
        if (VideoFeeder.getInstance() == null) {
            return false;
        }
        return VideoFeeder.getInstance().isFetchKeyFrameNeeded() || VideoFeeder.getInstance()
                .isLensDistortionCalibrationNeeded();
    }
}

# RosettaDrone — Neural Band

Can you fly a DJI drone with hand gestures? This unofficial RosettaDrone fork explores that idea using the Meta Neural Band. [Air Gestures](https://gitlab.com/896kb/air-gestures-android) reads the band’s muscle signals (EMG) and recognizes gestures; RosettaDrone turns those events into simulator inputs or, in experimental builds, aircraft commands.

Developed with AI assistance (or, let's be honest, entirely by AI, including this README).

This project is independent and is not affiliated with or endorsed by DJI, Meta, or the upstream developers.

## Demonstration video

https://github.com/user-attachments/assets/4eefb699-5e11-41f7-89c0-0a733da6e398

https://github.com/user-attachments/assets/d5e307df-8cc7-48ca-b59e-a59cf2694ee6

## Features

- **Gesture-controlled DJI flight:** Arm and take off, fly horizontally, climb or descend with swipes and sliders, and trigger auto-landing. The standard controller stays connected.
- **Flight Lab:** A virtual drone for trying gestures and adjusting bindings without connecting an aircraft.
- **FPV course:** A first-person view of the same simulation, not a feed from a real drone.
- **Flight Rehearsal:** A separate simulation mode with its own bindings and on-screen confirmations for virtual motor start and auto-landing.
- **Wrist preview:** Try continuous control by moving your wrist or forearm. This is simulation-only.

## Aircraft compatibility

**DJI Mini 2 / DJI Mini SE:** I tested a complete gesture-controlled flight: takeoff, horizontal movement, climb and descent using both swipes and sliders, and landing.

**Other models:** Other models are experimental and have not been flight-tested with this feature. A successful RosettaDrone connection does not confirm that Virtual Stick or the handoff back to the physical controller will work the same way. Start in the simulator, keep the physical controller ready, and do not rely on band control as your only means of controlling the aircraft.

## Android compatibility

Android 11 (API 30) was the test baseline. Newer Android versions have not been verified end to end. Build with the SDK versions listed below; you do not need to change the Gradle SDK settings just to try the APK on a newer phone.

## Download and installation

This fork uses OpenStreetMap instead of Google Maps. No Google Maps API key is required; DJI SDK registration still requires your own DJI App Key.

This snapshot is **source-only**. There is no public APK. The steps below build RosettaDrone; they do not yet reproduce a working two-app setup on a phone.

1. Clone this repository. Install **Git LFS**, **JDK 11**, **Android SDK Platform 33**, **NDK `22.0.7026061`** (pinned in Gradle), and **CMake** (`3.10.2.4988404` is the tested version; other versions may work). Set `JAVA_HOME` and `ANDROID_HOME` to point to your installations. Install [Android SDK Platform-Tools](https://developer.android.com/tools/adb) if you want to use `adb`.
2. From the repository root, run the helper to download and verify the two matching FFmpeg libraries from upstream RosettaDrone. CMake builds the DJI video JNI wrapper from source; there is no need to download the prebuilt wrapper.

   ```sh
   sh tools/fetch-upstream-ffmpeg.sh
   ```

3. Create `app/src/main/res/values/keys.xml` with the following content. Replace the placeholder with your own [DJI Mobile SDK App Key](https://developer.dji.com/mobile-sdk/documentation/quick-start/index.html) for the application ID `sq.rogue.rosettadrone` if you need DJI registration. A placeholder is sufficient to check compilation and packaging, not registration. Do not commit the key.

   ```xml
   <resources>
       <string name="dji_key" translatable="false">YOUR_DJI_APP_KEY</string>
   </resources>
   ```

4. Build the debug APK. To install it with USB debugging enabled and your Android phone connected, run the second command as well.

   ```sh
   ./gradlew :app:assembleDebug
   adb install app/build/outputs/apk/debug/app-debug.apk
   ```

The RosettaDrone debug build was assembled in a clean checkout with the upstream FFmpeg files and a placeholder key. That verifies compilation and packaging only. See [BUILD.md](BUILD.md) for dependency details.

**Companion app:** [AirGestures-DroneControl](https://github.com/sb-forge/AirGestures-DroneControl) is the companion for this experiment. The companion repository pins the matching `band-core` revision and includes the required patch; follow its build instructions to prepare the native dependency. The protected inputs, including wrist data, also require matching APK signing certificates. For self-built debug APKs, build both under the same user account on the same machine and use the same Android debug keystore. Do not assume a stock Air Gestures build can supply the protected inputs.

## Quick start: try the simulator first

If you already have a compatible Air Gestures build, pair the band in **Air Gestures** and check that **Controls** are on. For ordinary swipes, set the gestures you want to try to **Send to automation → No device** in the active profile.

1. Leave the aircraft disconnected. Open **Gesture preview (Neural Band)** from the RosettaDrone launch screen and enable **Receive Air Gestures**.
2. Choose **Flight Lab** or **FPV course**. Try a swipe and check the response on screen. Open **Gesture controls** to change bindings and step sizes.
3. To practice virtual motor start and auto-landing, turn on **Flight Rehearsal**. Its **Rehearsal controls** are separate from the ordinary gesture profile. Neither simulation mode sends commands to an aircraft.

### Enable band control in Drone mode

Live control requires a compatible Air Gestures build with the protected gesture relay. Keep the standard DJI controller connected and ready for manual takeover.

1. With the aircraft connected and grounded, open **Drone** on the RosettaDrone launch screen.
2. On the flight screen, tap **Enable band gestures**. If the screen already offers **Arm gesture takeoff**, that button can enable and arm band control together. If the app asks you to unlock Safety, read the prompt and proceed only when you’re ready. Follow the on-screen status.
3. For gesture takeoff, use **Arm gesture takeoff** if you haven’t armed it yet. Wait for RosettaDrone to confirm that Air Gestures is ready, then follow the on-screen prompt for the selected takeoff gesture. The screen button alone does not start the motors. See the gesture map below for takeoff and landing.

## Gesture mapping

### Movement and aircraft controls

Air Gestures recognizes the input; RosettaDrone decides what it does. These are the defaults unless noted. **Turn** changes heading; **Slide** moves sideways without turning. Use **Gesture controls** to change the movement bindings.

| Input | Action |
| --- | --- |
| Swipe up / down | Move forward / backward. |
| Swipe left / right | Turn left / right. Remap to **Slide left / right** for sideways movement without turning. |
| Swipe left / right with palm down | Descend / climb in steps. |
| Index left/right slider | Move forward / backward continuously. |
| Middle left/right slider | Descend / climb continuously. |
| Sideways slider (optional) | Assign a slider to **Slider · right / left** for continuous sideways movement. Unassigned by default. |
| Index double tap (default takeoff gesture) | On the ground, select **Arm gesture takeoff**, then make the gesture within 10 seconds. Arming alone does not start the motors. If DJI accepts the takeoff request, it starts the motors and lifts off. |
| Swipe down with palm down (default landing gesture) | In flight, the first swipe prompts for confirmation. Repeat the same swipe within four seconds to request auto-landing. If DJI asks for separate touchdown confirmation, check the landing surface and use a new pair of gestures. |

Swipes give a short movement command; sliders control speed while held away from center. Return the slider to center or release the pinch to stop that movement command. Takeoff and landing gestures can be reassigned separately from movement. A gesture assigned to landing takes precedence over its movement binding in flight.

### Simulator motor start and landing

- In **Flight Lab** and the **FPV course**, an **index double tap** starts the virtual motors.
- In **Flight Rehearsal**, the **index double tap** prompts you to confirm virtual motor start, and a **palm-down swipe down** prompts you to confirm simulated auto-landing. Rehearsal has its own bindings; the middle slider controls vertical movement by default.
- None of these simulator actions start real motors or send commands to an aircraft.

I found individual gestures less fun than flying with the sticks. That’s why I wanted to try continuous wrist control.

### Wrist control (simulation only)

The idea is to move the virtual drone continuously instead of issuing one command per gesture. Raising and lowering the forearm controls forward and backward movement, moving it sideways slides or turns the virtual drone, and rolling the palm controls climb and descent.

1. Connect the band in the compatible companion app and turn **Controls** on. In RosettaDrone, open **Gesture preview (Neural Band)** and turn on **Receive Air Gestures**. Leave **Flight Rehearsal** off.
2. Turn on **Enable wrist preview**, then tap **Calibrate wrist**. Follow the examples and capture four poses: forearm forward with thumb up; forearm lifted with elbow still; forearm swept to the right; palm rolled up with forearm forward. Return to neutral between the last three poses. Tap **Save**.
3. Choose whether left/right movement should **Slide sideways** or **Turn the nose**. Hold a comfortable neutral position and make a long index-and-thumb pinch. This sets the zero position and turns wrist mode on.
4. Move one axis at a time and watch the virtual drone. Return to your starting pose to stop movement, or use another long pinch to turn wrist mode off.

If the calibration screen shows no live wrist data, check the band connection, the companion’s **Controls** switch, and whether both apps were signed with the same certificate.

## Project status and maintenance

This is an experimental personal project, shared in the hope that others find it useful or build on it. It is provided as is and is not actively maintained. Updates may appear occasionally, but there is no commitment to bug fixes, new features, compatibility updates, or support. Pull requests are not actively reviewed. You’re welcome to fork and adapt the code under the applicable licenses.

## Acknowledgements and license

- [RosettaDrone](https://github.com/RosettaDrone/rosettadrone) provides the foundation for DJI integration. See the [upstream README](UPSTREAM-README.md), [project intent](INTENT.md), and [BSD 3-Clause License](LICENSE).
- [Air Gestures](https://gitlab.com/896kb/air-gestures-android), by 896kb and contributors, provides Meta Neural Band connectivity and gesture recognition under the MIT License.

This fork connects those projects and explores a new use for them. The original copyright notices and applicable license terms are retained. The DJI SDK, FFmpeg and other third-party components have their own terms.

package sq.rogue.rosettadrone;

final class BandPositionPolicy {
    private BandPositionPolicy() {}
    static String block(String mode, boolean vision, boolean inMode, boolean gpsPositionContinues) {
        switch (mode) {
            case "GPS_ATTI": case "HOVER": case "GPS_BLAKE": return null;
            case "ATTI": case "ATTI_HOVER": case "ATTI_LIMITED":
                return vision ? null : "No horizontal positioning (GPS or vision)";
            case "JOYSTICK":
                if (inMode) return vision || gpsPositionContinues ? null : "No horizontal positioning (GPS or vision)";
                return "DJI already in joystick mode";
            default: return "DJI flight mode does not support band control: " + mode;
        }
    }
}

package dev.onyxcat.onyxosd;

public class PlatformUtil {
    public enum OSType {WINDOWS, LINUX, UNKNOWN}
    public enum DisplayType {NONE, X11, WAYLAND, WINDOWS}

    public static final OSType osType = getOSType();
    public static final DisplayType displayType = getDisplayType();

    private static OSType getOSType(){
        String osName = System.getProperty("os.name", "").toLowerCase();
        if (osName.contains("windows")){return OSType.WINDOWS;}
        else if (osName.contains("linux")){return OSType.LINUX;}
        else return OSType.UNKNOWN;
    }

    private static DisplayType getDisplayType(){
        if (getOSType() == OSType.WINDOWS) return DisplayType.WINDOWS;
        else if (System.getenv("DISPLAY") != null) {return DisplayType.X11;}
        else if (System.getenv("WAYLAND_DISPLAY") != null) {return DisplayType.WAYLAND;}
        else return DisplayType.NONE;
    }

    public static boolean isLinux(){return PlatformUtil.osType == OSType.LINUX;}
    public static boolean isWindows(){return osType == OSType.WINDOWS;}
    public static boolean isX11(){return displayType == DisplayType.X11;}
    public static boolean isWayland(){return displayType == DisplayType.WAYLAND;}

}

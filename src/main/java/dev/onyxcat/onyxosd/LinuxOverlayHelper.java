package dev.onyxcat.onyxosd;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.lang.reflect.Method;

public final class LinuxOverlayHelper {

    // ---------- X11 和 Xext 接口 ----------
    private interface CustomX11 extends Library {
        CustomX11 INSTANCE = Native.load("X11", CustomX11.class);
        Pointer XOpenDisplay(String display_name);
        NativeLong XCreatePixmap(Pointer display, NativeLong w, int width, int height, int depth);
        Pointer XCreateGC(Pointer display, NativeLong drawable, NativeLong valuemask, Pointer values);
        void XSetForeground(Pointer display, Pointer gc, NativeLong foreground);
        void XSetFillStyle(Pointer display, Pointer gc, int fillStyle);
        void XFillRectangle(Pointer display, NativeLong drawable, Pointer gc,
                            int x, int y, int width, int height);
        void XFreeGC(Pointer display, Pointer gc);
        void XFlush(Pointer display);
    }

    private interface Xext extends Library {
        Xext INSTANCE = Native.load("Xext", Xext.class);
        // shapeOp: 0=ShapeBounding, 1=ShapeClip, 2=ShapeInput
        void XShapeCombineMask(Pointer display, NativeLong w,
                               int shapeOp, int x, int y, NativeLong shape, int shapeKind);
    }

    // 常量定义（来自 X11/extensions/shape.h）
    private static final int ShapeInput = 2;   // 只影响输入区域
    private static final int ShapeSet   = 0;   // 设置新形状
    private static final int FillSolid  = 0;   // 填充样式

    private static Pointer cachedDisplay = null;

    static {
        try {
            cachedDisplay = CustomX11.INSTANCE.XOpenDisplay(null);
            if (cachedDisplay == null) {
                System.err.println("无法连接到X11显示");
                System.exit(1);
            }
        } catch (Throwable t) {
            System.err.println("加载X11库失败: " + t.getMessage());
            System.exit(1);
        }
    }

    /**
     * 应用鼠标穿透（在窗口显示之后调用）。
     */
    public static void applyMouseTransparent(Stage stage) {
        NativeLong rawHandle = getXWindowHandle(stage);
        int width = (int) stage.getWidth();
        int height = (int) stage.getHeight();

        // 核心调用：使用 ShapeInput，只屏蔽鼠标事件
        makeInputTransparent(cachedDisplay, rawHandle, width, height);
    }

    // ---------- 私有方法 ----------
    private static NativeLong getXWindowHandle(Stage stage) {
        try {
            Method getPeer = Window.class.getDeclaredMethod("getPeer");
            getPeer.setAccessible(true);
            Object tkStage = getPeer.invoke(stage);

            Method getRawHandle = tkStage.getClass().getMethod("getRawHandle");
            getRawHandle.setAccessible(true);
            return new NativeLong((long) getRawHandle.invoke(tkStage));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 将窗口的输入形状设为一个全 0 的位图（无任何可点击区域），
     * 但保留绘制区域不变（因为使用 ShapeInput）。
     */
    private static void makeInputTransparent(Pointer display, NativeLong win, int width, int height) {
        // 1. 创建 1bit 位图
        NativeLong shape = CustomX11.INSTANCE.XCreatePixmap(display, win, width, height, 1);
        Pointer gc = CustomX11.INSTANCE.XCreateGC(display, shape, new NativeLong(0), null);

        // 2. 将位图全部填 0（表示无输入区域）
        CustomX11.INSTANCE.XSetFillStyle(display, gc, FillSolid);
        CustomX11.INSTANCE.XSetForeground(display, gc, new NativeLong(0)); // 颜色 0 = 透明
        CustomX11.INSTANCE.XFillRectangle(display, shape, gc, 0, 0, width, height);

        // 3. 关键：使用 ShapeInput 代替 ShapeBounding，避免影响绘制
        Xext.INSTANCE.XShapeCombineMask(display, win, ShapeInput, 0, 0, shape, ShapeSet);

        // 4. 清理
        CustomX11.INSTANCE.XFreeGC(display, gc);
        // 注意：Pixmap 可以不立即释放，X 服务器已经复制了它的内容
        CustomX11.INSTANCE.XFlush(display);
    }

    private LinuxOverlayHelper() {}
}

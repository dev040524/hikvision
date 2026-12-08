package com.cameramonitor;

import net.minecraft.client.MinecraftClient;

import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Копирование самой фотографии (изображения) в буфер обмена. Способы по порядку:
 * системная команда ОС (Windows — PowerShell, macOS — osascript, Linux — wl-copy / xclip), затем AWT.
 * Только если ничего не сработало, копируется путь к файлу — и об этом честно сообщается.
 */
public final class PhotoClipboard {
    public enum Result { IMAGE, PATH, FAIL }

    private PhotoClipboard() {}

    public static void copy(MinecraftClient c, Path file, Consumer<Result> done) {
        Thread t = new Thread(() -> {
            Result r = copyImage(file) ? Result.IMAGE : Result.PATH;
            if (r == Result.PATH) {
                try {
                    c.execute(() -> c.keyboard.setClipboard(file.toAbsolutePath().toString()));
                } catch (Throwable e) {
                    r = Result.FAIL;
                }
            }
            Result fr = r;
            c.execute(() -> done.accept(fr));
        }, "hikvision-clipboard");
        t.setDaemon(true);
        t.start();
    }

    private static boolean copyImage(Path file) {
        String os = System.getProperty("os.name", "").toLowerCase();
        boolean ok = false;
        try {
            if (os.contains("win")) ok = windows(file);
            else if (os.contains("mac")) ok = mac(file);
            else ok = linux(file);
        } catch (Throwable e) {
            CameraMonitorClient.LOG.warn("Копирование картинки системной командой не удалось", e);
        }
        if (!ok && !os.contains("mac")) ok = awt(file);
        if (!ok) CameraMonitorClient.LOG.warn("Картинку в буфер обмена скопировать не удалось (ОС: {})", os);
        return ok;
    }

    private static boolean run(ProcessBuilder pb) throws IOException, InterruptedException {
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process p = pb.start();
        if (!p.waitFor(15, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            return false;
        }
        return p.exitValue() == 0;
    }

    private static boolean windows(Path file) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-STA", "-Command",
                "Add-Type -AssemblyName System.Windows.Forms; Add-Type -AssemblyName System.Drawing; "
                        + "$i = [System.Drawing.Image]::FromFile($env:HV_IMG); "
                        + "try { [System.Windows.Forms.Clipboard]::SetImage($i) } finally { $i.Dispose() }");
        pb.environment().put("HV_IMG", file.toAbsolutePath().toString());
        return run(pb);
    }

    private static boolean mac(Path file) throws IOException, InterruptedException {
        Path script = Files.createTempFile("hikvision_clip", ".applescript");
        try {
            Files.write(script, List.of("set the clipboard to (read (POSIX file (system attribute \"HV_IMG\")) as «class PNGf»)"),
                    StandardCharsets.UTF_8);
            ProcessBuilder pb = new ProcessBuilder("osascript", script.toString());
            pb.environment().put("HV_IMG", file.toAbsolutePath().toString());
            return run(pb);
        } finally {
            Files.deleteIfExists(script);
        }
    }

    private static boolean linux(Path file) {
        String[][] cmds = {
                {"wl-copy", "--type", "image/png"},
                {"xclip", "-selection", "clipboard", "-t", "image/png", "-i", file.toAbsolutePath().toString()}};
        for (String[] cmd : cmds) {
            try {
                ProcessBuilder pb = new ProcessBuilder(cmd);
                if (cmd[0].equals("wl-copy")) pb.redirectInput(file.toFile());
                if (run(pb)) return true;
            } catch (Throwable ignored) {
                // команды может не быть — пробуем следующий способ
            }
        }
        return false;
    }

    private static boolean awt(Path file) {
        try {
            System.setProperty("java.awt.headless", "false"); // действует, если AWT ещё не запускался
            if (GraphicsEnvironment.isHeadless()) return false;
            Image img = javax.imageio.ImageIO.read(file.toFile());
            if (img == null) return false;
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new Transferable() {
                @Override public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.imageFlavor}; }
                @Override public boolean isDataFlavorSupported(DataFlavor f) { return DataFlavor.imageFlavor.equals(f); }
                @Override public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException {
                    if (!DataFlavor.imageFlavor.equals(f)) throw new UnsupportedFlavorException(f);
                    return img;
                }
            }, null);
            return true;
        } catch (Throwable e) {
            CameraMonitorClient.LOG.warn("AWT: картинка в буфер обмена не скопировалась", e);
            return false;
        }
    }
}

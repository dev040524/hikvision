package com.cameramonitor;

import com.cameramonitor.ui.Theme;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

public class ModConfig {
    public String theme = "classic";
    public double viewportScale = 0.85;
    /** Непрозрачность фона интерфейса (0 — полностью прозрачный, 1 — сплошной). */
    public double backgroundOpacity = 0.9;
    public boolean scanlines = true;
    public boolean useShader = true;
    public boolean sounds = true;
    /** Фотоаппарат: выбранный фильтр, экспозиция (шаги по 0,5 EV), сетка, таймер (с). */
    public String photoFilter = "none";
    public int photoEv = 0;
    public boolean photoGrid = false; // устарело: заменено на photoGridType
    /** Режим: false — P (авто), true — M (ручная экспозиция по ISO / выдержке / диафрагме). */
    public boolean photoManual = false;
    public int photoIso = 400;
    public int photoShutter = 125; // выдержка 1/x с
    public double photoAperture = 2.8;
    public int photoWb = 0;
    public boolean photoHdr = false;
    public int photoAspect = 0; // 0 — по экрану, затем 16:9, 4:3, 3:2, 1:1
    public int photoGridType = 0; // 0 выкл, 1 третей, 2 сетка 4×4, 3 крест
    public boolean photoMirror = true; // селфи: зеркальный снимок
    /** Фокус: 0 выкл (всё резко), 1 автофокус по центру кадра, 2 ручной (расстояние photoFocusDist, м). */
    public int photoFocus = 0;
    public double photoFocusDist = 5.0;
    public int photoTimer = 0;
    public boolean showCoords = false;
    public boolean openLastCamera = true;
    /** Запоминать положение взгляда (WASD) для каждой камеры. */
    public boolean rememberLook = true;
    public int autoCycleSeconds = 5;
    public int lookRange = 60;
    public boolean placeRequiresSneak = true;
    /** Камеры на голове и в руках существ. */
    public boolean carriedCameras = true;
    /** Ночное видение: усиление света, когда в зоне камеры темно (нужен шейдер). */
    public boolean nightVision = true;
    /** Дальше этого расстояния (в блоках) сигнал слабеет; в 1,5 раза дальше — пропадает. 0 — без ограничения. */
    public int signalRange = 128;
    /** Сила покачивания камеры в руке, % (0 — без покачивания). */
    public int handSway = 100;
    /** Капли дождя и пыль на объективе (только блочные камеры). */
    public boolean lensEffects = true;
    public int lensDust = 30;
    /** Чат в окне камеры: читать историю и писать сообщения. */
    public boolean chatEnabled = true;
    public int chatLines = 6;
    /** Через сколько секунд сообщения исчезают, пока поле ввода закрыто (0 — не исчезают). */
    public int chatFadeSeconds = 10;
    /** Автоповорот камеры: вправо, пауза, влево, пауза. */
    public int panSpeed = 15;
    public int panPause = 3;
    public int panRange = 45;
    /** Проверка новой версии на GitHub. */
    public boolean updateCheck = true;
    public boolean motionAlerts = true;
    public int motionRadius = 8;
    public boolean motionMobs = false;
    /** Префиксы имён голов (меняются только в файле конфига). */
    public String cameraPrefix = "Camera";
    public String monitorPrefix = "Monitor";

    private static ModConfig INSTANCE = new ModConfig();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("cameramonitor.json");
    }

    public static ModConfig get() {
        return INSTANCE;
    }

    public static void load() {
        Path p = path();
        if (Files.exists(p)) {
            try (Reader r = Files.newBufferedReader(p)) {
                ModConfig c = GSON.fromJson(r, ModConfig.class);
                if (c != null) INSTANCE = c;
            } catch (Exception e) {
                CameraMonitorClient.LOG.warn("Failed to read config", e);
            }
        }
        INSTANCE.sanitize();
        save();
    }

    public static void save() {
        try (Writer w = Files.newBufferedWriter(path())) {
            GSON.toJson(INSTANCE, w);
        } catch (Exception e) {
            CameraMonitorClient.LOG.warn("Failed to write config", e);
        }
    }

    private void sanitize() {
        theme = Theme.byId(theme).id();
        photoEv = Math.max(-PhotoMode.EV_MAX, Math.min(PhotoMode.EV_MAX, photoEv));
        if (photoGrid && photoGridType == 0) photoGridType = 1;
        photoGrid = false;
        photoGridType = Math.max(0, Math.min(3, photoGridType));
        photoFocus = Math.max(0, Math.min(2, photoFocus));
        photoFocusDist = Math.max(0.4, Math.min(100.0, photoFocusDist));
        photoWb = Math.max(0, Math.min(PhotoMode.WB.length - 1, photoWb));
        photoAspect = Math.max(0, Math.min(PhotoMode.ASPECTS.length - 1, photoAspect));
        if (java.util.Arrays.stream(PhotoMode.ISOS).noneMatch(v -> v == photoIso)) photoIso = 400;
        if (java.util.Arrays.stream(PhotoMode.SHUTTERS).noneMatch(v -> v == photoShutter)) photoShutter = 125;
        if (java.util.Arrays.stream(PhotoMode.APERTURES).noneMatch(v -> v == photoAperture)) photoAperture = 2.8;
        photoTimer = Math.max(0, Math.min(10, photoTimer));
        if (photoFilter == null || java.util.Arrays.stream(PhotoMode.FILTERS).noneMatch(photoFilter::equals)) photoFilter = "none";
        viewportScale = Math.max(0.5, Math.min(1.0, viewportScale));
        lookRange = Math.max(0, Math.min(90, lookRange));
        backgroundOpacity = Math.max(0.0, Math.min(1.0, backgroundOpacity));
        autoCycleSeconds = Math.max(1, Math.min(120, autoCycleSeconds));
        motionRadius = Math.max(2, Math.min(32, motionRadius));
        signalRange = Math.max(0, Math.min(1024, signalRange));
        handSway = Math.max(0, Math.min(300, handSway));
        lensDust = Math.max(0, Math.min(100, lensDust));
        chatLines = Math.max(2, Math.min(20, chatLines));
        panSpeed = Math.max(1, Math.min(120, panSpeed));
        panPause = Math.max(0, Math.min(60, panPause));
        panRange = Math.max(5, Math.min(90, panRange));
        chatFadeSeconds = Math.max(0, Math.min(120, chatFadeSeconds));
        if (cameraPrefix == null || cameraPrefix.isBlank()) cameraPrefix = "Camera";
        if (monitorPrefix == null || monitorPrefix.isBlank()) monitorPrefix = "Monitor";
    }
}

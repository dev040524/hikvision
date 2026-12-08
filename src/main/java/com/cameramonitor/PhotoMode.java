package com.cameramonitor;

import com.cameramonitor.ui.PhotoGalleryScreen;
import com.cameramonitor.ui.PhotoHud;
import com.cameramonitor.ui.PhotoMenuScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.Perspective;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * Фотоаппарат — голова игрока с названием «Фото аппарат».
 *
 * Интерфейс камеры — не экран, а режим: пока он включён, игрок свободно ходит и поворачивает камеру мышью,
 * поверх картинки рисуется видоискатель (PhotoHud), а нажатия ЛКМ / ПКМ / клавиши инвентаря перехватываются
 * и не доходят до игры. Всё происходит на клиенте: серверу ничего не отправляется, характеристики игрока
 * не меняются (замедление — масштабирование вектора движения во время ввода, см. InputMixin).
 */
public final class PhotoMode {
    public static final String[] FILTERS = {"none", "vintage", "noir", "sepia", "cinematic", "cold", "warm", "vhs"};
    public static final int[] TIMERS = {0, 2, 5, 10};
    public static final float SLOWDOWN = 0.35f;
    public static final int EV_MAX = 6; // компенсация экспозиции: ±3 EV шагами по 0,5
    public static final int[] ISOS = {100, 200, 400, 800, 1600, 3200, 6400};
    public static final int[] SHUTTERS = {4000, 2000, 1000, 500, 250, 125, 60, 30, 15}; // выдержка 1/x с
    public static final double[] APERTURES = {1.8, 2.8, 4.0, 5.6, 8.0, 11.0, 16.0};
    public static final String[] WB = {"auto", "daylight", "cloudy", "shade", "tungsten", "fluorescent"};
    public static final int[][] ASPECTS = {{0, 0}, {16, 9}, {4, 3}, {3, 2}, {1, 1}}; // {0,0} — как экран
    public static final String[] GRIDS = {"off", "thirds", "grid", "cross"};

    private static boolean active, selfie, tripod, shotPending, fxApplied, hooked;
    private static double tripX, tripY, tripZ;
    private static float tripYaw, tripPitch;
    private static Hand hand = Hand.MAIN_HAND;
    private static Perspective prevPerspective = Perspective.FIRST_PERSON;
    private static float zoom = 1f;
    private static long openedAt, timerEnd, flashAt;
    private static int timerShown;
    private static final boolean[] prev = new boolean[12];

    private PhotoMode() {}

    // ------------------------------------------------------------------ регистрация

    public static void init() {
        ClientTickEvents.START_CLIENT_TICK.register(PhotoMode::tick);
        // Пока включён режим, обычные элементы HUD (хотбар, прицел, полоски) скрыты — видна только картинка и видоискатель.
        Identifier[] hide = {VanillaHudElements.HOTBAR, VanillaHudElements.CROSSHAIR, VanillaHudElements.HEALTH_BAR,
                VanillaHudElements.ARMOR_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR,
                VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.INFO_BAR, VanillaHudElements.HELD_ITEM_TOOLTIP};
        for (Identifier id : hide) {
            HudElementRegistry.replaceElement(id, before -> (ctx, tick) -> {
                if (!active) before.render(ctx, tick);
            });
        }
        // Запасной путь: если миксин InGameHud не применился, видоискатель рисуется как обычный элемент HUD.
        HudElementRegistry.addLast(Identifier.of(CameraMonitorClient.MOD_ID, "photo_hud"), (ctx, tick) -> {
            if (active && !hudHooked) hudFrame(ctx, MinecraftClient.getInstance());
        });
    }

    private static boolean hudHooked;

    /**
     * Кадр интерфейса в режиме съёмки. Вызывается из InGameHudMixin вместо всего игрового интерфейса:
     * хотбар, мини-карты и HUD любых модов не рисуются, виден только видоискатель.
     */
    public static void hudFrame(net.minecraft.client.gui.DrawContext ctx, MinecraftClient c) {
        if (c.currentScreen != null && !(c.currentScreen instanceof PhotoMenuScreen)) return;
        if (consumeShot(c)) return; // кадр съёмки — только картинка, без видоискателя
        PhotoHud.render(ctx, c);
    }

    public static void markHudHooked() { hudHooked = true; }

    /** Колесо мыши: зум (в селфи не работает). Возвращает true, если прокрутку нужно поглотить. */
    public static boolean scroll(double amount) {
        if (!active) return false;
        if (!selfie && amount != 0) {
            zoom = Math.max(1f, Math.min(6f, zoom * (float) Math.pow(1.18, amount > 0 ? 1 : -1)));
            if (zoom < 1.01f) zoom = 1f;
        }
        return true;
    }

    // ------------------------------------------------------------------ предмет

    public static boolean isCamera(ItemStack s) {
        if (s == null || s.isEmpty() || !s.isOf(Items.PLAYER_HEAD)) return false;
        Text n = s.get(DataComponentTypes.CUSTOM_NAME);
        if (n == null) return false;
        String v = n.getString().replace(' ', ' ').trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return v.equals("фото аппарат") || v.equals("фотоаппарат") || v.equals("photo camera");
    }

    // ------------------------------------------------------------------ состояние

    public static boolean active() { return active; }
    public static boolean selfie() { return selfie; }
    public static boolean tripod() { return tripod; }
    public static float zoom() { return zoom; }
    public static long flashAt() { return flashAt; }
    public static int timerRemaining() { return timerEnd > 0 ? (int) Math.ceil((timerEnd - System.currentTimeMillis()) / 1000.0) : 0; }

    public static int filterIndex() {
        String f = ModConfig.get().photoFilter;
        for (int i = 0; i < FILTERS.length; i++) if (FILTERS[i].equals(f)) return i;
        return 0;
    }

    public static String filterId() { return FILTERS[filterIndex()]; }

    /** Коэффициент скорости ходьбы (вызывается из InputMixin при каждом чтении ввода). */
    public static float moveFactor() {
        hooked = true;
        return active && !tripod ? SLOWDOWN : 1f;
    }

    /** Рука, в которой камера, — правая ли (для позы руки в селфи). */
    public static boolean armIsRight() {
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (p == null) return true;
        boolean mainRight = p.getMainArm() == Arm.RIGHT;
        return hand == Hand.MAIN_HAND ? mainRight : !mainRight;
    }

    // ------------------------------------------------------------------ включение / выключение

    public static void open(MinecraftClient c, Hand h) {
        if (active || c.player == null) return;
        active = true;
        hand = h;
        selfie = false;
        tripod = false;
        zoom = 1f;
        timerEnd = 0;
        shotPending = false;
        openedAt = System.currentTimeMillis();
        prevPerspective = c.options.getPerspective();
        c.options.setPerspective(Perspective.FIRST_PERSON);
        for (int i = 0; i < prev.length; i++) prev[i] = true; // уже зажатые клавиши не считаем нажатиями
        applyFilter(c);
        Sfx.photoOpen();
    }

    public static void close(MinecraftClient c) {
        if (!active) return;
        active = false;
        selfie = false;
        tripod = false;
        shotPending = false;
        timerEnd = 0;
        CameraView.INSTANCE.deactivate();
        if (fxApplied) PostFx.clear(c);
        fxApplied = false;
        c.options.setPerspective(prevPerspective);
        Sfx.photoClose();
    }

    /** Выход из мира: без звуков, текстуры освобождаются в потоке рендера. */
    public static void reset(MinecraftClient c) {
        active = false;
        selfie = false;
        tripod = false;
        shotPending = false;
        timerEnd = 0;
        fxApplied = false;
        releaseDof(c);
        CameraView.INSTANCE.deactivate();
        PhotoStore.release(c);
    }

    // ------------------------------------------------------------------ фильтры и экспозиция

    private static String suffix(int ev) { return ev == 0 ? "0" : ev > 0 ? "p" + ev : "m" + (-ev); }

    private static double log2(double v) { return Math.log(v) / Math.log(2); }

    /** Итоговая экспозиция в шагах по 0,5 EV: компенсация + (в режиме M) ISO, выдержка и диафрагма относительно ISO 400, 1/125, F2.8. */
    public static int evSteps() {
        ModConfig cfg = ModConfig.get();
        double ev = cfg.photoEv * 0.5;
        if (cfg.photoManual) ev += log2(cfg.photoIso / 400.0) + log2(125.0 / cfg.photoShutter) - 2 * log2(cfg.photoAperture / 2.8);
        return Math.max(-EV_MAX, Math.min(EV_MAX, (int) Math.round(ev * 2)));
    }

    private static int darkness(MinecraftClient c) {
        if (c.world == null || c.player == null) return 0;
        return Math.max(0, 15 - c.world.getLightLevel(c.player.getBlockPos()));
    }

    /** Автоматические значения (режим P): чем темнее вокруг, тем выше ISO и длиннее выдержка. */
    public static int autoIso(MinecraftClient c) { return ISOS[Math.min(ISOS.length - 1, Math.round(darkness(c) * 0.4f))]; }

    public static int autoShutter(MinecraftClient c) { return new int[]{500, 250, 125, 60, 30, 15}[Math.min(5, darkness(c) / 3)]; }

    public static int isoNow(MinecraftClient c) { return ModConfig.get().photoManual ? ModConfig.get().photoIso : autoIso(c); }

    public static int shutterNow(MinecraftClient c) { return ModConfig.get().photoManual ? ModConfig.get().photoShutter : autoShutter(c); }

    public static double apertureNow() { return ModConfig.get().photoManual ? ModConfig.get().photoAperture : 2.8; }

    public static void applyFilter(MinecraftClient c) {
        if (!active) return;
        ModConfig cfg = ModConfig.get();
        int steps = evSteps();
        if (cfg.photoFocus != 0 && dofStrength() > 0.02f) { // глубина резкости: цепочка с проходом размытия по глубине
            updateDof(c);
            fxApplied = PostFx.applyNamed(c, "photo_dof_" + filterId() + "_" + suffix(steps) + "_" + cfg.photoWb);
            return;
        }
        if (filterId().equals("none") && steps == 0 && cfg.photoWb == 0) {
            if (fxApplied) PostFx.clear(c);
            fxApplied = false;
            return;
        }
        fxApplied = PostFx.applyNamed(c, "photo_" + filterId() + "_" + suffix(steps) + "_" + cfg.photoWb);
    }

    public static void setFilter(MinecraftClient c, int index) {
        ModConfig.get().photoFilter = FILTERS[Math.floorMod(index, FILTERS.length)];
        ModConfig.save();
        applyFilter(c);
    }

    public static void changeEv(MinecraftClient c, int delta) {
        ModConfig cfg = ModConfig.get();
        cfg.photoEv = Math.max(-EV_MAX, Math.min(EV_MAX, cfg.photoEv + delta));
        ModConfig.save();
        applyFilter(c);
    }

    private static int idx(int[] arr, int v) {
        for (int i = 0; i < arr.length; i++) if (arr[i] == v) return i;
        return 0;
    }

    public static void toggleManual(MinecraftClient c) {
        ModConfig cfg = ModConfig.get();
        cfg.photoManual = !cfg.photoManual;
        if (cfg.photoManual) { // начинаем с текущих автоматических значений
            cfg.photoIso = autoIso(c);
            cfg.photoShutter = autoShutter(c);
        }
        ModConfig.save();
        applyFilter(c);
    }

    public static void stepIso(MinecraftClient c, int d) {
        ModConfig cfg = ModConfig.get();
        cfg.photoIso = ISOS[Math.max(0, Math.min(ISOS.length - 1, idx(ISOS, cfg.photoIso) + d))];
        ModConfig.save();
        applyFilter(c);
    }

    public static void stepShutter(MinecraftClient c, int d) {
        ModConfig cfg = ModConfig.get();
        cfg.photoShutter = SHUTTERS[Math.max(0, Math.min(SHUTTERS.length - 1, idx(SHUTTERS, cfg.photoShutter) + d))];
        ModConfig.save();
        applyFilter(c);
    }

    public static void stepAperture(MinecraftClient c, int d) {
        ModConfig cfg = ModConfig.get();
        int i = 0;
        for (int k = 0; k < APERTURES.length; k++) if (APERTURES[k] == cfg.photoAperture) i = k;
        cfg.photoAperture = APERTURES[Math.max(0, Math.min(APERTURES.length - 1, i + d))];
        ModConfig.save();
        applyFilter(c);
    }

    public static void stepWb(MinecraftClient c, int d) {
        ModConfig cfg = ModConfig.get();
        cfg.photoWb = Math.floorMod(cfg.photoWb + d, WB.length);
        ModConfig.save();
        applyFilter(c);
    }

    public static void toggleHdr() {
        ModConfig.get().photoHdr = !ModConfig.get().photoHdr;
        ModConfig.save();
    }

    public static void stepAspect(int d) {
        ModConfig cfg = ModConfig.get();
        cfg.photoAspect = Math.floorMod(cfg.photoAspect + d, ASPECTS.length);
        ModConfig.save();
    }

    public static void toggleMirror() {
        ModConfig.get().photoMirror = !ModConfig.get().photoMirror;
        ModConfig.save();
    }

    public static void cycleTimer() {
        ModConfig cfg = ModConfig.get();
        int i = idx(TIMERS, cfg.photoTimer);
        cfg.photoTimer = TIMERS[(i + 1) % TIMERS.length];
        ModConfig.save();
    }

    /** Сетка: выкл → правило третей → 4×4 → крест. */
    public static void toggleGrid() {
        ModConfig cfg = ModConfig.get();
        cfg.photoGridType = (cfg.photoGridType + 1) % GRIDS.length;
        ModConfig.save();
    }

    // ------------------------------------------------------------------ глубина резкости и фокус

    private static net.minecraft.client.texture.NativeImageBackedTexture dofTex;
    private static final Identifier DOF_ID = Identifier.of(CameraMonitorClient.MOD_ID, "textures/effect/photo_params.png");

    /** Сила размытия от диафрагмы (F1.8 — сильное, F16 — почти нет) и зума. */
    public static float dofStrength() {
        double ap = apertureNow();
        int i = 0;
        for (int k = 0; k < APERTURES.length; k++) if (APERTURES[k] == ap) i = k;
        float[] s = {1.0f, 0.65f, 0.4f, 0.22f, 0.1f, 0.04f, 0f};
        return Math.min(1f, s[i] * (1f + 0.35f * (zoom - 1f)));
    }

    /**
     * Параметры размытия передаются шейдеру через маленькую динамическую текстуру (4×1):
     * R — режим (0 выкл, 128 автофокус по центру кадра, 255 ручной), G — расстояние фокуса (логарифмическая шкала 0,4…100 м),
     * B — сила размытия. Так не нужен отдельный пост-эффект на каждое значение.
     */
    public static void updateDof(MinecraftClient c) {
        ModConfig cfg = ModConfig.get();
        if (dofTex == null) {
            dofTex = new net.minecraft.client.texture.NativeImageBackedTexture("cameramonitor_photo_params", 4, 1, false);
            c.getTextureManager().registerTexture(DOF_ID, dofTex);
        }
        net.minecraft.client.texture.NativeImage img = dofTex.getImage();
        if (img == null) return;
        int mode = cfg.photoFocus == 0 ? 0 : cfg.photoFocus == 1 ? 128 : 255;
        double v = Math.log(Math.max(0.4, Math.min(100.0, cfg.photoFocusDist)) / 0.4) / Math.log(250.0);
        int g = (int) Math.round(Math.max(0, Math.min(1, v)) * 255);
        int b = Math.round(Math.max(0f, Math.min(1f, dofStrength())) * 255);
        img.setColorArgb(0, 0, 0xFF000000 | mode << 16 | g << 8 | b);
        dofTex.upload();
    }

    private static void releaseDof(MinecraftClient c) {
        if (dofTex != null) c.getTextureManager().destroyTexture(DOF_ID);
        dofTex = null;
    }

    /** Фокус: выкл → автофокус → ручной. */
    public static void cycleFocus(MinecraftClient c) {
        ModConfig cfg = ModConfig.get();
        cfg.photoFocus = (cfg.photoFocus + 1) % 3;
        ModConfig.save();
        applyFilter(c);
    }

    public static void stepFocusDist(MinecraftClient c, double factor) {
        ModConfig cfg = ModConfig.get();
        cfg.photoFocusDist = Math.max(0.4, Math.min(100.0, cfg.photoFocusDist * factor));
        if (cfg.photoFocus != 0) updateDof(c);
    }

    // ------------------------------------------------------------------ штатив

    /** Штатив: камера остаётся на месте и в том направлении, где её поставили; игрок свободно ходит и может попасть в кадр. */
    public static void toggleTripod(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null) return;
        if (tripod) {
            tripod = false;
            CameraView.INSTANCE.deactivate();
            c.options.setPerspective(Perspective.FIRST_PERSON);
        } else {
            if (selfie) { selfie = false; CameraView.INSTANCE.deactivate(); }
            Vec3d eye = p.getEyePos();
            tripX = eye.x;
            tripY = eye.y;
            tripZ = eye.z;
            tripYaw = p.getYaw();
            tripPitch = p.getPitch();
            tripod = true;
            c.options.setPerspective(Perspective.THIRD_PERSON_BACK); // от третьего лица игрок виден в кадре
        }
        applyFilter(c);
        Sfx.photoClick();
    }

    public static void toggleSelfie(MinecraftClient c) {
        if (tripod) toggleTripod(c);
        selfie = !selfie;
        zoom = 1f;
        c.options.setPerspective(selfie ? Perspective.THIRD_PERSON_FRONT : Perspective.FIRST_PERSON);
        if (!selfie) CameraView.INSTANCE.deactivate();
        applyFilter(c); // смена вида может сбросить пост-эффект
        Sfx.photoClick();
    }

    // ------------------------------------------------------------------ тик

    private static boolean edge(long win, int key, int slot) {
        boolean down = GLFW.glfwGetKey(win, key) == GLFW.GLFW_PRESS;
        boolean fire = down && !prev[slot];
        prev[slot] = down;
        return fire;
    }

    private static void tick(MinecraftClient c) {
        if (!active) return;
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null || !isCamera(p.getStackInHand(hand)) || p.hurtTime > 0
                || c.currentScreen instanceof GameMenuScreen) {
            close(c);
            return;
        }
        if (c.currentScreen != null) return; // открыто меню/галерея/чат — управление камерой приостановлено

        // Нажатия, которые иначе сработали бы в игре (удар, использование, инвентарь, выброс), забираем себе.
        boolean exit = false, gallery = false;
        int shots = 0;
        while (c.options.useKey.wasPressed()) exit = true;
        while (c.options.attackKey.wasPressed()) shots++;
        while (c.options.inventoryKey.wasPressed()) gallery = true; // именно назначенная игроком клавиша
        while (c.options.dropKey.wasPressed()) { /* камеру не выбрасываем */ }
        while (c.options.swapHandsKey.wasPressed()) { /* и не перекладываем */ }
        // Остальные привязки (чат, команды, список игроков, клавиши других модов) — тоже не доходят до игры.
        net.minecraft.client.option.KeyBinding[] keep = {c.options.forwardKey, c.options.backKey, c.options.leftKey,
                c.options.rightKey, c.options.jumpKey, c.options.sneakKey};
        for (net.minecraft.client.option.KeyBinding k : c.options.allKeys) {
            boolean move = false;
            for (net.minecraft.client.option.KeyBinding m : keep) if (m == k) move = true;
            if (move) continue;
            while (k.wasPressed()) { /* поглощаем */ }
            k.setPressed(false);
        }
        p.setSprinting(false);

        // Если миксин ввода не сработал — запасное замедление по скорости (без изменения характеристик).
        if (!hooked && System.currentTimeMillis() - openedAt > 1500) {
            Vec3d v = p.getVelocity();
            p.setVelocity(v.x * 0.6, v.y, v.z * 0.6);
        }

        if (exit) {
            close(c);
            return;
        }
        if (gallery) {
            c.setScreen(new PhotoGalleryScreen());
            return;
        }

        long w = c.getWindow().getHandle();
        if (edge(w, GLFW.GLFW_KEY_V, 0)) toggleSelfie(c);
        boolean kL = edge(w, GLFW.GLFW_KEY_LEFT, 1), kR = edge(w, GLFW.GLFW_KEY_RIGHT, 2);
        boolean kU = edge(w, GLFW.GLFW_KEY_UP, 3), kD = edge(w, GLFW.GLFW_KEY_DOWN, 4);
        if (!tripod) { // на штативе стрелки наводят камеру
            if (kL) { setFilter(c, filterIndex() - 1); Sfx.photoClick(); }
            if (kR) { setFilter(c, filterIndex() + 1); Sfx.photoClick(); }
            if (kU) { changeEv(c, 1); Sfx.photoFocus(); }
            if (kD) { changeEv(c, -1); Sfx.photoFocus(); }
        }
        if (edge(w, GLFW.GLFW_KEY_T, 9)) { toggleTripod(c); }
        if (edge(w, GLFW.GLFW_KEY_F, 8)) { cycleFocus(c); Sfx.photoFocus(); }
        ModConfig fc = ModConfig.get();
        if (fc.photoFocus == 2) { // ручной фокус: PageUp — дальше, PageDown — ближе
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_PAGE_UP) == GLFW.GLFW_PRESS) stepFocusDist(c, 1.03);
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_PAGE_DOWN) == GLFW.GLFW_PRESS) stepFocusDist(c, 1 / 1.03);
        }
        if (fc.photoFocus != 0 && dofStrength() > 0.02f) updateDof(c); // зум меняет силу размытия
        if (edge(w, GLFW.GLFW_KEY_G, 5)) { toggleGrid(); Sfx.photoClick(); }
        if (edge(w, GLFW.GLFW_KEY_B, 6)) { cycleTimer(); Sfx.photoClick(); }
        if (edge(w, GLFW.GLFW_KEY_R, 7)) {
            c.setScreen(new PhotoMenuScreen());
            return;
        }

        // зум (в селфи камера на вытянутой руке — зума нет)
        if (tripod) {
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_X) == GLFW.GLFW_PRESS) zoom = Math.min(6f, zoom * 1.05f);
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_Z) == GLFW.GLFW_PRESS) zoom = Math.max(1f, zoom / 1.05f);
            float turn = 1.4f / Math.max(1f, zoom);
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_LEFT) == GLFW.GLFW_PRESS) tripYaw -= turn;
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_RIGHT) == GLFW.GLFW_PRESS) tripYaw += turn;
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_UP) == GLFW.GLFW_PRESS) tripPitch = Math.max(-89f, tripPitch - turn);
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_DOWN) == GLFW.GLFW_PRESS) tripPitch = Math.min(89f, tripPitch + turn);
            CameraView.INSTANCE.setAbsolute(new Vec3d(tripX, tripY, tripZ), tripYaw, tripPitch, zoom);
        } else if (!selfie) {
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_X) == GLFW.GLFW_PRESS) zoom = Math.min(6f, zoom * 1.05f); // и колёсико мыши (scroll)
            if (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_Z) == GLFW.GLFW_PRESS) zoom = Math.max(1f, zoom / 1.05f);
            if (zoom > 1.001f) CameraView.INSTANCE.setOffset(0f, 0f, zoom);
            else CameraView.INSTANCE.deactivate();
        } else {
            CameraView.INSTANCE.setSelfie(armIsRight());
            // камера уходит влево/вправо от игрока в сторону его движения (A / D)
            boolean strafeR = c.options.rightKey.isPressed(), strafeL = c.options.leftKey.isPressed();
            if (strafeR && !strafeL) CameraView.INSTANCE.selfieTarget(1f);
            else if (strafeL && !strafeR) CameraView.INSTANCE.selfieTarget(-1f);
        }

        // спуск и таймер
        if (shots > 0) {
            if (timerEnd > 0) { // повторное нажатие отменяет таймер
                timerEnd = 0;
                Sfx.photoClick();
            } else {
                int sec = ModConfig.get().photoTimer;
                if (sec <= 0) {
                    shotPending = true;
                } else {
                    timerEnd = System.currentTimeMillis() + sec * 1000L;
                    timerShown = sec;
                    Sfx.photoTimer();
                }
            }
        }
        if (timerEnd > 0) {
            int left = timerRemaining();
            if (System.currentTimeMillis() >= timerEnd) {
                timerEnd = 0;
                shotPending = true;
            } else if (left != timerShown) {
                timerShown = left;
                Sfx.photoTimer();
            }
        }
    }

    /** Вызывается из видоискателя в начале кадра: если пора снимать — снимает и просит не рисовать интерфейс. */
    private static boolean consumeShot(MinecraftClient c) {
        if (!shotPending) return false;
        shotPending = false;
        flashAt = System.currentTimeMillis();
        Sfx.photoShutter();
        ModConfig cfg = ModConfig.get();
        int[] asp = ASPECTS[cfg.photoAspect];
        float noise = 0.0105f * (float) log2(Math.max(100, isoNow(c)) / 100.0); // шум зависит от ISO
        PhotoStore.capture(c, new PhotoDevelop.Params(asp[0], asp[1], selfie && cfg.photoMirror, cfg.photoHdr, noise));
        return true;
    }
}

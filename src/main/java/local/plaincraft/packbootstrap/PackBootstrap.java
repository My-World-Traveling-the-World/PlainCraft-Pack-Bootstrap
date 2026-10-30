package local.plaincraft.packbootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 整合包自带文件引导器。
 *
 * <h2>职责</h2>
 * 把原本需要随整合包手工分发的几份「客户端文件」打进本 mod 的 jar，
 * 在**游戏启动最早阶段**（{@link PreLaunchEntrypoint}，早于所有
 * {@code ClientModInitializer}）检查目标位置，缺什么补什么。
 *
 * <p>目前搬运两份文件：</p>
 * <ol>
 *   <li>{@code minemenu/menu.json} —— MineMenu 的菜单定义。</li>
 *   <li>{@code shaderpacks/photon_v1.3b.zip.txt} —— Iris 为光影
 *       {@code photon_v1.3b.zip} 保存的设置文件（Iris 的命名规则是
 *       {@code <光影文件名>.txt}）。</li>
 * </ol>
 *
 * <h2>🔴 为什么必须用 preLaunch 而不是 ClientModInitializer</h2>
 * MineMenu 在自己的 {@code ClientHandler.onInitializeClient()} 里就调用了
 * {@code MineMenuCommon.loadMenuJson(FabricLoader.getGameDir().toFile())}，
 * 而该方法内部对 {@code menu.json} 的处理是：
 * <pre>
 *   menuFolder = new File(gameDir, "minemenu");
 *   menuFile   = new File(menuFolder, "menu.json");
 *   if (!menuFile.exists()) MenuLoader.save(...);   // 写【默认空菜单】
 *   MenuLoader.load(..., menuFile);
 * </pre>
 * 也就是说：**只要 MineMenu 先跑且文件不存在，它就会写一份空菜单，玩家的菜单就没了**。
 *
 * <p>而 Fabric 的 entrypoint 执行顺序按「依赖拓扑 + 字母序」决定，本包有 300+ 个
 * 带 client entrypoint 的 mod，**无法保证我们排在 MineMenu 之前**。
 * {@code preLaunch} 在所有 entrypoint 之前执行，是唯一可靠的时序。</p>
 *
 * <h2>覆盖策略</h2>
 * <b>「缺失才补」+「托管文件随版本升级」</b>：
 * <ul>
 *   <li><b>玩家自建文件</b>（如 {@code minemenu/menu.json}）—— 已存在就<b>完全不动</b>，
 *       绝不覆盖玩家自己改过的内容。</li>
 *   <li><b>我们托管的配置</b>（{@link Entry#managed()}）—— 若磁盘上的文件与
 *       <b>上一版 payload 的指纹</b>一致（说明玩家没改过），则随 {@link #PAYLOAD_VERSION}
 *       升级自动替换为新版；若指纹不匹配（玩家改过），则尊重玩家改动，只记 INFO。</li>
 * </ul>
 *
 * <h2>🔴 为什么需要「托管 + 指纹」而不是单纯的「缺失才补」</h2>
 * 初版仅实现「缺失才补」，导致 <b>payload 更新后老玩家永远拿不到新参数</b>——
 * 文件早已存在，{@code release()} 直接返回 false。
 * 典型事故（2026-09-19）：光影画质方案已重调（开启环境反射/实体阴影、
 * 阴影分辨率 1024→2048、体积云步数 40×20→28×16），但客户端
 * {@code shaderpacks/photon_v1.3b.zip.txt} 仍是旧版，玩家看不到任何变化。
 *
 * <p>指纹方案解决了这个矛盾：<b>能区分「玩家没动过」与「玩家改过」</b>，
 * 前者自动升级、后者保持不动，两边都不牺牲。</p>
 *
 * <h2>失败处理</h2>
 * 任何异常只记 WARN/ERROR，<b>绝不抛出</b>：本 mod 是「锦上添花」，
 * 不能因为一个文件复制失败就让玩家进不去游戏。
 */
public final class PackBootstrap implements PreLaunchEntrypoint {

    /** 与 jar 内 payload 目录内容对应的版本号；改动 payload 时同步 +1。 */
    static final String PAYLOAD_VERSION = "4";

    /** 记录已释放版本的标记文件名（写在各目标文件同级，便于排查）。 */
    private static final String MARKER_NAME = ".plaincraft-pack-bootstrap";

    /** 记录「上一版 payload 指纹」的文件，用于判断玩家是否改过托管文件。 */
    private static final String FINGERPRINT_NAME = ".plaincraft-pack-bootstrap.sha256";

    private static final Logger LOGGER = LoggerFactory.getLogger("PlainCraft Pack Bootstrap");

    /**
     * 一个待释放条目。
     *
     * @param jarPath  jar 内的资源路径
     * @param dest    游戏目录下的相对目标路径
     * @param label   日志里用的可读名
     * @param managed 是否为「我们托管的配置」——true 时随版本升级自动替换
     *                （仅当磁盘文件与上一版 payload 指纹一致，即玩家未改动）
     */
    private record Entry(String jarPath, String dest, String label, boolean managed) {}

    private static final List<Entry> ENTRIES = List.of(
            // MineMenu 菜单：玩家会自己增删条目 ⇒ 永不覆盖，仅缺失时补默认。
            new Entry("payload/minemenu/menu.json",
                    "minemenu/menu.json",
                    "MineMenu 菜单定义",
                    false),
            // Iris 光影参数：属于整合包统一调校的画质方案，玩家一般不改 ⇒ 托管升级。
            new Entry("payload/shaderpacks/photon_v1.3b.zip.txt",
                    "shaderpacks/photon_v1.3b.zip.txt",
                    "Iris 光影设置 (photon_v1.3b)",
                    true)
    );

    @Override
    public void onPreLaunch() {
        Path gameDir;
        try {
            gameDir = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir();
        } catch (Throwable failure) {
            LOGGER.warn("Pack bootstrap skipped: cannot resolve game directory", failure);
            return;
        }

        List<String> restored = new ArrayList<>();
        List<String> failed = new ArrayList<>();

        for (Entry entry : ENTRIES) {
            try {
                if (release(gameDir, entry)) {
                    restored.add(entry.dest());
                }
            } catch (Throwable failure) {
                failed.add(entry.label());
                LOGGER.warn("Pack bootstrap failed for {} ({}): {}",
                        entry.label(), entry.dest(), failure.toString());
            }
        }

        if (restored.isEmpty() && failed.isEmpty()) {
            LOGGER.info("Pack bootstrap: all {} bundled file(s) already present.",
                    ENTRIES.size());
        } else {
            if (!restored.isEmpty()) {
                LOGGER.info("Pack bootstrap restored {} bundled file(s): {}",
                        restored.size(), String.join(", ", restored));
            }
            if (!failed.isEmpty()) {
                LOGGER.warn("Pack bootstrap could not restore {} file(s): {}",
                        failed.size(), String.join(", ", failed));
            }
        }
    }

    /**
     * 释放单个条目。
     *
     * <p>决策逻辑：</p>
     * <ol>
     *   <li>目标不存在或为空 ⇒ <b>写入</b>。</li>
     *   <li>目标已存在：
     *     <ul>
     *       <li>条目<b>非托管</b>（如 MineMenu 菜单）⇒ 不动。</li>
     *       <li>条目<b>托管</b>且磁盘文件 SHA-256 == 上一版 payload 指纹
     *           ⇒ 说明玩家没改过，<b>升级为新版</b>。</li>
     *       <li>条目<b>托管</b>但指纹不匹配 ⇒ 玩家改过，<b>不动</b>。</li>
     *     </ul>
     *   </li>
     * </ol>
     *
     * @return true 表示本次确实写入了文件；false 表示未改动
     */
    private static boolean release(Path gameDir, Entry entry) throws IOException {
        Path dest = gameDir.resolve(entry.dest());
        boolean exists = Files.isRegularFile(dest) && Files.size(dest) > 0L;

        if (exists) {
            if (!entry.managed()) {
                // 非托管：已有内容一律不动，避免覆盖玩家改动。
                return false;
            }
            // 托管：仅当磁盘内容与我们上一版发出的完全一致（玩家没改过）才升级。
            String previous = readFingerprint(gameDir, entry.dest());
            if (previous == null) {
                // 没有历史指纹（老版本 bootstrap 写的文件，或首次运行新逻辑）
                // ⇒ 保守起见不覆盖，并把当前内容记为基线，下次升级即可接管。
                writeFingerprint(gameDir, entry.dest(), sha256(dest));
                LOGGER.info("Pack bootstrap adopted {} as managed baseline (no prior fingerprint).",
                        entry.dest());
                return false;
            }
            String current = sha256(dest);
            if (!previous.equalsIgnoreCase(current)) {
                LOGGER.info("Pack bootstrap keeps player-modified {} (fingerprint differs).",
                        entry.dest());
                // 更新基线为玩家当前内容，避免后续每次都重复比较失败。
                writeFingerprint(gameDir, entry.dest(), current);
                return false;
            }
            LOGGER.info("Pack bootstrap upgrading managed {} (player-unmodified).", entry.dest());
        }

        // 从本 mod 的 jar 内读资源（用本类的 ClassLoader，兼容开发与生产环境）。
        try (InputStream in = PackBootstrap.class.getClassLoader()
                .getResourceAsStream(entry.jarPath())) {
            if (in == null) {
                throw new IOException("payload missing inside mod jar: " + entry.jarPath());
            }
            Path parent = dest.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            // 先写临时文件再原子移动：避免中途失败留下半截文件，
            // 反而让 MineMenu 读到损坏 JSON。
            Path temp = Files.createTempFile(
                    parent != null ? parent : gameDir,
                    ".pack-bootstrap-", ".tmp");
            try {
                Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
                if (Files.size(temp) <= 0L) {
                    throw new IOException("payload is empty: " + entry.jarPath());
                }
                Files.move(temp, dest,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException failure) {
                try { Files.deleteIfExists(temp); } catch (IOException ignored) {}
                throw failure;
            }
        }

        // 记下本次发出的内容指纹，供下一版判断「玩家是否改过」。
        writeFingerprint(gameDir, entry.dest(), sha256(dest));
        writeMarker(gameDir);
        return true;
    }

    /** 计算文件 SHA-256（小写十六进制）。 */
    private static String sha256(Path file) throws IOException {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            try (InputStream in = Files.newInputStream(file)) {
                int read;
                while ((read = in.read(buffer)) > 0) {
                    digest.update(buffer, 0, read);
                }
            }
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest.digest()) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IOException("SHA-256 unavailable", impossible);
        }
    }

    /** 指纹文件路径：{@code <gameDir>/<FINGERPRINT_NAME>}，内容为 {@code dest=sha256} 行。 */
    private static Path fingerprintFile(Path gameDir) {
        return gameDir.resolve(FINGERPRINT_NAME);
    }

    /** 读取某个 dest 上一次记录的指纹；无记录返回 null。 */
    private static String readFingerprint(Path gameDir, String dest) {
        Path file = fingerprintFile(gameDir);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                int eq = line.indexOf('=');
                if (eq > 0 && line.substring(0, eq).trim().equals(dest)) {
                    return line.substring(eq + 1).trim();
                }
            }
        } catch (IOException ignored) {
            // 读不到就当没有指纹（保守：不覆盖）。
        }
        return null;
    }

    /** 写入/更新某个 dest 的指纹记录。失败不影响主流程。 */
    private static void writeFingerprint(Path gameDir, String dest, String hash) {
        Path file = fingerprintFile(gameDir);
        try {
            java.util.Map<String, String> all = new java.util.LinkedHashMap<>();
            if (Files.isRegularFile(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    int eq = line.indexOf('=');
                    if (eq > 0) {
                        all.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                    }
                }
            }
            all.put(dest, hash);
            StringBuilder sb = new StringBuilder();
            sb.append("#PlainCraft Pack Bootstrap payload fingerprints").append(System.lineSeparator());
            sb.append("#payloadVersion=").append(PAYLOAD_VERSION).append(System.lineSeparator());
            for (java.util.Map.Entry<String, String> e : all.entrySet()) {
                sb.append(e.getKey()).append('=').append(e.getValue()).append(System.lineSeparator());
            }
            Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException | UncheckedIOException ignored) {
            // 指纹只是升级判断用，写不了就退化为「不覆盖」。
        }
    }

    /** 写一个标记文件，便于事后确认是哪个版本释放的。失败不影响主流程。 */
    private static void writeMarker(Path gameDir) {
        try {
            Path marker = gameDir.resolve(MARKER_NAME);
            Files.writeString(marker,
                    "payloadVersion=" + PAYLOAD_VERSION + System.lineSeparator(),
                    StandardCharsets.UTF_8);
        } catch (IOException | UncheckedIOException ignored) {
            // 标记只是诊断用，写不了就算了。
        }
    }
}

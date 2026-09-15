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
 * <b>「缺失才补」</b>：目标文件已存在就<b>完全不动</b>，绝不覆盖玩家自己改过的内容。
 * 想重新分发新版内容时，改 {@link #PAYLOAD_VERSION} 即可让部署者手工删掉旧文件，
 * 或由后续版本按需扩展策略 —— 当前刻意不自动覆盖，避免吞掉玩家改动。
 *
 * <h2>失败处理</h2>
 * 任何异常只记 WARN/ERROR，<b>绝不抛出</b>：本 mod 是「锦上添花」，
 * 不能因为一个文件复制失败就让玩家进不去游戏。
 */
public final class PackBootstrap implements PreLaunchEntrypoint {

    /** 与 jar 内 payload 目录内容对应的版本号；改动 payload 时同步 +1。 */
    static final String PAYLOAD_VERSION = "1";

    /** 记录已释放版本的标记文件名（写在各目标文件同级，便于排查）。 */
    private static final String MARKER_NAME = ".plaincraft-pack-bootstrap";

    private static final Logger LOGGER = LoggerFactory.getLogger("PlainCraft Pack Bootstrap");

    /**
     * 一个待释放条目。
     *
     * @param jarPath  jar 内的资源路径
     * @param dest    游戏目录下的相对目标路径
     * @param label   日志里用的可读名
     */
    private record Entry(String jarPath, String dest, String label) {}

    private static final List<Entry> ENTRIES = List.of(
            new Entry("payload/minemenu/menu.json",
                    "minemenu/menu.json",
                    "MineMenu 菜单定义"),
            new Entry("payload/shaderpacks/photon_v1.3b.zip.txt",
                    "shaderpacks/photon_v1.3b.zip.txt",
                    "Iris 光影设置 (photon_v1.3b)")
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
     * @return true 表示本次确实写入了文件；false 表示目标已存在、未改动
     */
    private static boolean release(Path gameDir, Entry entry) throws IOException {
        Path dest = gameDir.resolve(entry.dest());
        if (Files.isRegularFile(dest) && Files.size(dest) > 0L) {
            // 「缺失才补」：已有内容一律不动，避免覆盖玩家改动。
            return false;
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

        writeMarker(gameDir);
        return true;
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

package SwapManhunt.swapManhunt;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

public class SwapManhunt extends JavaPlugin implements Listener {

    private Player runner1;
    private Player runner2;
    private Player activeRunner;
    private Player inactiveRunner;
    private Location holdingLocation;
    private boolean enableSprinting = true;
    private boolean enableSneak = true;
    private int swapIntervalSeconds = 60;
    private int effectStrength = 255;
    private boolean isRunning = false;
    private BukkitRunnable swapTask;
    private BukkitRunnable countdownTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadConfig();

        SwapManhuntCommand command = new SwapManhuntCommand(this);
        getCommand("swapmanhunt").setExecutor(command);
        getCommand("swapmanhunt").setTabCompleter(command);

        getServer().getPluginManager().registerEvents(this, this);

        getLogger().info("SwapManhunt 플러그인 활성화!");
    }

    @Override
    public void onDisable() {
        stopSwap();
        getLogger().info("SwapManhunt 플러그인 비활성화!");
    }

    private void loadConfig() {
        reloadConfig();
        enableSprinting = getConfig().getBoolean("enableSprinting", true);
        enableSneak = getConfig().getBoolean("enableSneak", true);
        swapIntervalSeconds = Math.max(10, getConfig().getInt("swapIntervalSeconds", 60));
        effectStrength = Math.min(255, Math.max(1, getConfig().getInt("effectStrength", 255)));
        String worldName = getConfig().getString("holdingLocation.world", "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            getLogger().warning("설정의 월드 '" + worldName + "'이(가) 유효하지 않습니다. 기본 월드 사용.");
            world = Bukkit.getWorlds().get(0);
        }
        double x = getConfig().getDouble("holdingLocation.x", 0);
        double y = getConfig().getDouble("holdingLocation.y", 1000);
        double z = getConfig().getDouble("holdingLocation.z", 0);
        holdingLocation = new Location(world, x, y, z);
    }

    public void startSwap(CommandSender sender) {
        if (isRunning) {
            sender.sendMessage("§c맨헌트가 이미 실행 중입니다!");
            return;
        }
        if (runner1 == null || runner2 == null) {
            sender.sendMessage("§c러너가 설정되지 않았습니다! /swapmanhunt setrunners <플레이어1> <플레이어2> 사용");
            return;
        }
        if (!runner1.isOnline() || !runner2.isOnline()) {
            sender.sendMessage("§c러너 중 한 명 이상이 오프라인입니다!");
            return;
        }

        activeRunner = runner1;
        inactiveRunner = runner2;
        setupInactive(inactiveRunner);
        isRunning = true;

        swapTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!isRunning || !runner1.isOnline() || !runner2.isOnline()) {
                    stopSwap();
                    getServer().broadcastMessage("§e러너 접속 끊김으로 맨헌트가 중지되었습니다!");
                    return;
                }
                switchRunners();
            }
        };
        swapTask.runTaskTimer(this, swapIntervalSeconds * 20L, swapIntervalSeconds * 20L);

        countdownTask = new BukkitRunnable() {
            int countdown = 10;

            @Override
            public void run() {
                if (!isRunning) return;
                if (countdown > 0) {
                    for (Player player : Bukkit.getOnlinePlayers()) {
                        player.sendActionBar(Component.text("러너 스왑까지 " + countdown + "초!", NamedTextColor.YELLOW));
                    }
                    countdown--;
                } else {
                    countdown = 10; // Reset for next cycle
                }
            }
        };
        countdownTask.runTaskTimer(this, (swapIntervalSeconds - 10) * 20L, 20L); // Run every second starting 10s before swap

        getServer().broadcastMessage("§a맨헌트 시작! 러너: " + runner1.getName() + ", " + runner2.getName());
        sender.sendMessage("§a스왑 주기: " + swapIntervalSeconds + "초, 스프린트: " + (enableSprinting ? "켜짐" : "꺼짐") + ", 스니크: " + (enableSneak ? "켜짐" : "꺼짐"));
    }

    public void stopSwap() {
        if (!isRunning) return;
        isRunning = false;
        if (swapTask != null) {
            swapTask.cancel();
            swapTask = null;
        }
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (inactiveRunner != null && inactiveRunner.isOnline()) {
            inactiveRunner.removePotionEffect(PotionEffectType.BLINDNESS);
            inactiveRunner.setGameMode(GameMode.SURVIVAL);
            inactiveRunner.teleport(inactiveRunner.getWorld().getSpawnLocation());
        }
        if (activeRunner != null && activeRunner.isOnline()) {
            activeRunner.removePotionEffect(PotionEffectType.BLINDNESS);
            activeRunner.setGameMode(GameMode.SURVIVAL);
        }
        runner1 = null;
        runner2 = null;
        activeRunner = null;
        inactiveRunner = null;
        getServer().broadcastMessage("§e맨헌트가 중지되고 모든 효과가 제거되었습니다!");
    }

    public void reloadSwapConfig(CommandSender sender) {
        int oldInterval = swapIntervalSeconds;
        loadConfig();
        if (isRunning && swapTask != null) {
            swapTask.cancel();
            countdownTask.cancel();
            swapTask = new BukkitRunnable() {
                @Override
                public void run() {
                    if (!isRunning || !runner1.isOnline() || !runner2.isOnline()) {
                        stopSwap();
                        getServer().broadcastMessage("§e러너 접속 끊김으로 맨헌트가 중지되었습니다!");
                        return;
                    }
                    switchRunners();
                }
            };
            swapTask.runTaskTimer(this, swapIntervalSeconds * 20L, swapIntervalSeconds * 20L);
            countdownTask = new BukkitRunnable() {
                int countdown = 10;

                @Override
                public void run() {
                    if (!isRunning) return;
                    if (countdown > 0) {
                        for (Player player : Bukkit.getOnlinePlayers()) {
                            player.sendActionBar(Component.text("러너 스왑까지 " + countdown + "초!", NamedTextColor.YELLOW));
                        }
                        countdown--;
                    } else {
                        countdown = 10; // Reset for next cycle
                    }
                }
            };
            countdownTask.runTaskTimer(this, (swapIntervalSeconds - 10) * 20L, 20L);
            sender.sendMessage("§a스왑 주기가 " + swapIntervalSeconds + "초로 업데이트되었습니다.");
        }
        sender.sendMessage("§aSwapManhunt 설정이 다시 로드되었습니다! 스프린트: " + (enableSprinting ? "켜짐" : "꺼짐") + ", 스니크: " + (enableSneak ? "켜짐" : "꺼짐"));
    }

    private void switchRunners() {
        if (activeRunner == null || inactiveRunner == null || !activeRunner.isOnline() || !inactiveRunner.isOnline()) {
            stopSwap();
            return;
        }

        Location loc = activeRunner.getLocation();
        ItemStack[] inventoryContents = activeRunner.getInventory().getContents().clone();
        ItemStack[] armorContents = activeRunner.getInventory().getArmorContents().clone();
        ItemStack offHand = activeRunner.getInventory().getItemInOffHand().clone();
        double health = activeRunner.getHealth();
        int food = activeRunner.getFoodLevel();
        float saturation = activeRunner.getSaturation();
        float exhaustion = activeRunner.getExhaustion();
        float exp = activeRunner.getExp();
        int level = activeRunner.getLevel();
        Collection<PotionEffect> effects = activeRunner.getActivePotionEffects();

        Player temp = activeRunner;
        activeRunner = inactiveRunner;
        inactiveRunner = temp;

        activeRunner.teleport(loc);
        activeRunner.getInventory().setContents(inventoryContents);
        activeRunner.getInventory().setArmorContents(armorContents);
        activeRunner.getInventory().setItemInOffHand(offHand);
        activeRunner.setHealth(Math.min(health, activeRunner.getMaxHealth()));
        activeRunner.setFoodLevel(food);
        activeRunner.setSaturation(saturation);
        activeRunner.setExhaustion(exhaustion);
        activeRunner.setExp(exp);
        activeRunner.setLevel(level);

        for (PotionEffect e : activeRunner.getActivePotionEffects()) {
            activeRunner.removePotionEffect(e.getType());
        }
        activeRunner.addPotionEffects(effects);

        setupInactive(inactiveRunner);
        getServer().broadcastMessage("§e러너 교체! " + activeRunner.getName() + "이(가) 이제 활성 러너입니다.");
    }

    private void setupInactive(Player player) {
        if (player == null || !player.isOnline()) return;
        player.getInventory().clear();
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setSaturation(20);
        player.setExhaustion(0);
        player.setExp(0);
        player.setLevel(0);

        for (PotionEffect e : player.getActivePotionEffects()) {
            player.removePotionEffect(e.getType());
        }

        player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, Integer.MAX_VALUE, effectStrength));

        player.setGameMode(GameMode.ADVENTURE);
        player.teleport(holdingLocation);
    }

    public void setRunners(CommandSender sender, String player1, String player2) {
        Player p1 = Bukkit.getPlayer(player1);
        Player p2 = Bukkit.getPlayer(player2);
        if (p1 == null || p2 == null) {
            sender.sendMessage("§c플레이어 중 한 명 이상을 찾을 수 없습니다!");
            return;
        }
        if (p1.equals(p2)) {
            sender.sendMessage("§c러너는 서로 다른 플레이어여야 합니다!");
            return;
        }
        if (!p1.isOnline() || !p2.isOnline()) {
            sender.sendMessage("§c러너 중 한 명 이상이 오프라인입니다!");
            return;
        }
        runner1 = p1;
        runner2 = p2;
        sender.sendMessage("§a러너 설정: " + p1.getName() + ", " + p2.getName());
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (event.getPlayer().equals(inactiveRunner)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerSprint(PlayerToggleSprintEvent event) {
        Player player = event.getPlayer();
        if (player.equals(inactiveRunner) && isRunning) {
            event.setCancelled(true);
            if (event.isSprinting()) { // Only toggle when starting sprint
                enableSprinting = !enableSprinting;
                getConfig().set("enableSprinting", enableSprinting);
                saveConfig();
                showToggleStatus(player);
            }
        } else if (!enableSprinting && player.equals(activeRunner)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerSneak(PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        if (player.equals(inactiveRunner) && isRunning) {
            event.setCancelled(true);
            if (event.isSneaking()) { // Only toggle when starting sneak
                enableSneak = !enableSneak;
                getConfig().set("enableSneak", enableSneak);
                saveConfig();
                showToggleStatus(player);
            }
        } else if (!enableSneak && player.equals(activeRunner)) {
            event.setCancelled(true);
        }
    }

    private void showToggleStatus(Player player) {
        player.showTitle(Title.title(
                Component.text("스프린트: " + (enableSprinting ? "켜짐" : "꺼짐") + "\n스니크: " + (enableSneak ? "켜짐" : "꺼짐"),
                        enableSprinting && enableSneak ? NamedTextColor.GREEN : NamedTextColor.RED),
                Component.text("스프린트 또는 스니크 키로 토글", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(2000), Duration.ofMillis(500))
        ));
    }

    @EventHandler
    public void onVehicleEnter(VehicleEnterEvent event) {
        if (event.getEntered() instanceof Player player && player.equals(inactiveRunner)) {
            event.setCancelled(true);
            player.sendMessage("§c대기실에서는 탈것에 탈 수 없습니다!");
        }
    }

    private class SwapManhuntCommand implements CommandExecutor, TabCompleter {
        private final SwapManhunt plugin;

        public SwapManhuntCommand(SwapManhunt plugin) {
            this.plugin = plugin;
        }

        @Override
        public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!sender.hasPermission("swapmanhunt.admin")) {
                sender.sendMessage("§c이 명령어를 사용할 권한이 없습니다!");
                return true;
            }

            if (args.length == 0) {
                sender.sendMessage("§e사용법: /swapmanhunt [on|off|setrunners|startswap|reload]");
                sender.sendMessage("§e- on/startswap: 맨헌트 시작");
                sender.sendMessage("§e- off: 맨헌트 중지 및 상태 초기화");
                sender.sendMessage("§e- setrunners <플레이어1> <플레이어2>: 러너 설정");
                sender.sendMessage("§e- reload: 설정 다시 로드");
                return true;
            }

            switch (args[0].toLowerCase()) {
                case "on":
                case "startswap":
                    plugin.startSwap(sender);
                    break;
                case "off":
                    plugin.stopSwap();
                    break;
                case "setrunners":
                    if (args.length != 3) {
                        sender.sendMessage("§c사용법: /swapmanhunt setrunners <플레이어1> <플레이어2>");
                        return true;
                    }
                    plugin.setRunners(sender, args[1], args[2]);
                    break;
                case "reload":
                    plugin.reloadSwapConfig(sender);
                    break;
                default:
                    sender.sendMessage("§c알 수 없는 명령어입니다! 사용: on, off, setrunners, startswap, reload");
            }
            return true;
        }

        @Override
        public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
            List<String> completions = new ArrayList<>();
            if (!sender.hasPermission("swapmanhunt.admin")) {
                return completions;
            }

            if (args.length == 1) {
                completions.addAll(Arrays.asList("on", "off", "setrunners", "startswap", "reload"));
            } else if (args.length == 2 && args[0].equalsIgnoreCase("setrunners")) {
                completions.addAll(Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName)
                        .collect(Collectors.toList()));
            } else if (args.length == 3 && args[0].equalsIgnoreCase("setrunners")) {
                completions.addAll(Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName)
                        .filter(name -> !name.equalsIgnoreCase(args[1]))
                        .collect(Collectors.toList()));
            }

            return completions.stream()
                    .filter(completion -> completion.toLowerCase().startsWith(args[args.length - 1].toLowerCase()))
                    .collect(Collectors.toList());
        }
    }
}
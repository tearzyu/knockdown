addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, downTicks + 20, 0, false, false, true));
        p.sendMessage(«§cВы сбиты с ног!»);
        BukkitTask t = Bukkit.getScheduler().runTaskLater(this, () -> standUp(p, true), downTicks);
        downed.put(p.getUniqueId(), t);

        // Через тик, когда урон от удара уже применён
        Bukkit.getScheduler().runTask(this, () -> {
            if (!p.isOnline()  p.isDead()  !isDowned(p)) return;
            p.setHealth(Math.min(downedHealth, maxHealthOf(p)));
        });
    }

    private void standUp(Player p, boolean applySlow) {
        BukkitTask t = downed.remove(p.getUniqueId());
        if (t != null) t.cancel();
        if (!p.isOnline()) return;
        p.setPose(Pose.STANDING, false);
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        if (applySlow && !p.isDead()) {
            double target = Math.min(standUpHealth, maxHealthOf(p));
            p.setHealth(Math.max(p.getHealth(), target));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, slowTicks, slowAmp));
            p.sendMessage(«§eВы поднялись, но едва держитесь на ногах.»);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!isDowned(p)) return;
        Location from = e.getFrom(), to = e.getTo();
        if (to == null) return;
        if (from.getX() != to.getX() || from.getZ() != to.getZ()) {
            e.setTo(new Location(from.getWorld(), from.getX(), to.getY(), from.getZ(),
                    to.getYaw(), to.getPitch()));
        }
    }

    @EventHandler
    public void onJump(PlayerJumpEvent e) {
        if (isDowned(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (isDowned(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onAttack(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && isDowned(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        standUp(e.getEntity(), false);
    }

    // Выход в анкунсии = смерть
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!isDowned(p)) return;
        BukkitTask t = downed.remove(p.getUniqueId());
        if (t != null) t.cancel();
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        p.setPose(Pose.STANDING, false);
        p.setHealth(0);
    }
}

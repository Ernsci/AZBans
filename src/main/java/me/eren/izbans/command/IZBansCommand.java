package me.eren.izbans.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.eren.izbans.config.PluginConfig;
import me.eren.izbans.event.PunishIssueEvent;
import me.eren.izbans.event.PunishLiftEvent;
import me.eren.izbans.lang.LangManager;
import me.eren.izbans.model.KnownPlayer;
import me.eren.izbans.model.Punishment;
import me.eren.izbans.model.PunishmentStatus;
import me.eren.izbans.model.PunishmentType;
import me.eren.izbans.screens.ScreenRenderer;
import me.eren.izbans.service.FreezeManager;
import me.eren.izbans.service.PlayerKnowledgeService;
import me.eren.izbans.service.PunishmentService;
import me.eren.izbans.service.TemplateManager;
import me.eren.izbans.service.Templates;
import me.eren.izbans.service.TeleportManager;
import me.eren.izbans.service.WebhookService;
import me.eren.izbans.storage.Database;
import me.eren.izbans.util.CommandFlags;
import me.eren.izbans.util.DurationParser;
import me.eren.izbans.util.IdGenerator;
import me.eren.izbans.util.IpUtil;
import me.eren.izbans.util.TimeFormatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import me.eren.izbans.util.SchedulerCompat;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class IZBansCommand {

    private static final String DISCORD_INVITE = "https://discord.gg/MwjpYSA5jg";

    private final Plugin plugin;
    private final PluginConfig config;
    private final LangManager lang;
    private final ScreenRenderer screens;
    private final PunishmentService punishments;
    private final PlayerKnowledgeService knowledge;
    private final Database db;
    private final FreezeManager freeze;
    private final TeleportManager teleports;
    private final Templates templates;
    private final WebhookService webhook;
    private final Set<java.util.UUID> ipExempt;

    public IZBansCommand(Plugin plugin, PluginConfig config, LangManager lang, ScreenRenderer screens,
                     PunishmentService punishments, PlayerKnowledgeService knowledge, Database db,
                     FreezeManager freeze, TeleportManager teleports, Templates templates, WebhookService webhook,
                     Set<java.util.UUID> ipExempt) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.screens = screens;
        this.punishments = punishments;
        this.knowledge = knowledge;
        this.db = db;
        this.freeze = freeze;
        this.teleports = teleports;
        this.templates = templates;
        this.webhook = webhook;
        this.ipExempt = ipExempt;
        initSuggestions();
    }

    private SuggestionProvider<CommandSourceStack> userSuggestions;
    private SuggestionProvider<CommandSourceStack> durationSuggestions;
    private SuggestionProvider<CommandSourceStack> reasonSuggestions;
    private SuggestionProvider<CommandSourceStack> templateSuggestions;

    private void initSuggestions() {
        userSuggestions = (ctx, builder) -> {
            String input = builder.getRemainingLowerCase();
            Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(input))
                    .sorted().forEach(builder::suggest);
            knowledge.snapshotByUuid().values().stream().map(KnownPlayer::name)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(input))
                    .distinct().sorted().limit(20).forEach(builder::suggest);
            return builder.buildFuture();
        };
        durationSuggestions = (ctx, builder) -> {
            List.of("1h", "1d", "7d", "30d", "2w", "1mo", "1y").forEach(builder::suggest);
            return builder.buildFuture();
        };
        reasonSuggestions = (ctx, builder) -> {
            String input = builder.getRemainingLowerCase();
            config.reasonPresets.stream()
                    .filter(r -> r.toLowerCase(Locale.ROOT).startsWith(input))
                    .forEach(builder::suggest);
            return builder.buildFuture();
        };
        templateSuggestions = (ctx, builder) -> {
            String input = builder.getRemainingLowerCase();
            templates.current().templates().keySet().stream()
                    .filter(n -> n.startsWith(input))
                    .forEach(builder::suggest);
            return builder.buildFuture();
        };
    }

    public com.mojang.brigadier.tree.LiteralCommandNode<CommandSourceStack> buildAdmin() {
        return Commands.literal("izbans")
                .executes(ctx -> help(ctx))
                .then(Commands.literal("help").executes(ctx -> help(ctx)))
                .then(Commands.literal("preview").requires(src -> src.getSender().hasPermission("izbans.preview"))
                        .then(Commands.argument("screen", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    builder.suggest("ban");
                                    builder.suggest("mute");
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> preview(ctx))))
                .then(Commands.literal("staffhistory").requires(src -> src.getSender().hasPermission("izbans.staffhistory"))
                        .then(Commands.argument("staff", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> staffHistory(ctx, IntegerArgumentType.getInteger(ctx, "page"))))
                                .executes(ctx -> staffHistory(ctx, 1))))
                .then(Commands.literal("staffstats").requires(src -> src.getSender().hasPermission("izbans.staffstats"))
                        .then(Commands.argument("staff", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("days", IntegerArgumentType.integer(1))
                                        .executes(ctx -> staffStats(ctx, IntegerArgumentType.getInteger(ctx, "days"))))
                                .executes(ctx -> staffStats(ctx, 30))))
                .then(Commands.literal("use").requires(src -> src.getSender().hasPermission("izbans.use"))
                        .then(Commands.argument("template", StringArgumentType.word()).suggests(templateSuggestions)
                                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                        .then(Commands.argument("flags", StringArgumentType.greedyString())
                                                .executes(ctx -> useTemplate(ctx, StringArgumentType.getString(ctx, "flags"))))
                                        .executes(ctx -> useTemplate(ctx, "")))))
                .then(Commands.literal("templates").requires(src -> src.getSender().hasPermission("izbans.templates"))
                        .executes(ctx -> listTemplates(ctx)))
                .then(Commands.literal("ipexempt").requires(src -> src.getSender().hasPermission("izbans.ipexempt"))
                        .then(Commands.literal("add")
                                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                        .executes(ctx -> ipExempt(ctx, true))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                        .executes(ctx -> ipExempt(ctx, false))))
                        .then(Commands.literal("list").executes(ctx -> ipExemptList(ctx))))
                .then(Commands.literal("reload").requires(src -> src.getSender().hasPermission("izbans.reload"))
                        .executes(ctx -> reload(ctx)))
                .then(Commands.literal("support")
                        .executes(ctx -> support(ctx)))
                .build();
    }

    public java.util.List<com.mojang.brigadier.tree.LiteralCommandNode<CommandSourceStack>> buildDirectCommands() {
        java.util.List<com.mojang.brigadier.tree.LiteralCommandNode<CommandSourceStack>> nodes = new java.util.ArrayList<>();
        nodes.add(Commands.literal("tempban").requires(src -> src.getSender().hasPermission("izbans.ban"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("duration", StringArgumentType.word()).suggests(durationSuggestions)
                                .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                        .executes(ctx -> tempban(ctx, false)))))
                .build());
        nodes.add(Commands.literal("permban").requires(src -> src.getSender().hasPermission("izbans.ban"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                .executes(ctx -> permban(ctx))))
                .build());
        nodes.add(Commands.literal("tempmute").requires(src -> src.getSender().hasPermission("izbans.mute"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("duration", StringArgumentType.word()).suggests(durationSuggestions)
                                .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                        .executes(ctx -> tempmute(ctx)))))
                .build());
        nodes.add(Commands.literal("unban").requires(src -> src.getSender().hasPermission("izbans.unban"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                .executes(ctx -> unban(ctx, true))))
                .executes(ctx -> unban(ctx, false))
                .build());
        nodes.add(Commands.literal("unmute").requires(src -> src.getSender().hasPermission("izbans.unmute"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                .executes(ctx -> unmute(ctx, true))))
                .executes(ctx -> unmute(ctx, false))
                .build());
        nodes.add(Commands.literal("kick").requires(src -> src.getSender().hasPermission("izbans.kick"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                .executes(ctx -> kick(ctx))))
                .build());
        nodes.add(Commands.literal("warn").requires(src -> src.getSender().hasPermission("izbans.warn"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                .executes(ctx -> warn(ctx))))
                .build());
        nodes.add(Commands.literal("check").requires(src -> src.getSender().hasPermission("izbans.check"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .executes(ctx -> check(ctx)))
                .build());
        nodes.add(Commands.literal("history").requires(src -> src.getSender().hasPermission("izbans.history"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> history(ctx, IntegerArgumentType.getInteger(ctx, "page"))))
                        .executes(ctx -> history(ctx, 1)))
                .build());
        nodes.add(Commands.literal("alts").requires(src -> src.getSender().hasPermission("izbans.alts"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .executes(ctx -> alts(ctx)))
                .build());
        nodes.add(Commands.literal("banlist").requires(src -> src.getSender().hasPermission("izbans.banlist"))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> banlist(ctx, IntegerArgumentType.getInteger(ctx, "page"))))
                .executes(ctx -> banlist(ctx, 1))
                .build());
        nodes.add(Commands.literal("mutelist").requires(src -> src.getSender().hasPermission("izbans.banlist"))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> mutelist(ctx, IntegerArgumentType.getInteger(ctx, "page"))))
                .executes(ctx -> mutelist(ctx, 1))
                .build());
        nodes.add(Commands.literal("note").requires(src -> src.getSender().hasPermission("izbans.note"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .then(Commands.argument("text", StringArgumentType.greedyString())
                                .executes(ctx -> note(ctx))))
                .build());
        nodes.add(Commands.literal("freeze").requires(src -> src.getSender().hasPermission("izbans.freeze"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .executes(ctx -> freeze(ctx)))
                .build());
        nodes.add(Commands.literal("tp").requires(src -> src.getSender().hasPermission("izbans.tp"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .executes(ctx -> tp(ctx)))
                .build());
        nodes.add(Commands.literal("tphere").requires(src -> src.getSender().hasPermission("izbans.tp"))
                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                        .executes(ctx -> tphere(ctx)))
                .build());
        nodes.add(Commands.literal("tpback").requires(src -> src.getSender().hasPermission("izbans.tp"))
                .executes(ctx -> tpback(ctx))
                .build());
        return nodes;
    }

    private int help(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        sender.sendMessage(lang.get("prefix"));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/tempban|/permban|/tempmute|/unban|/unmute|/kick|/warn <user> [duration] [reason]")));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/check|/history|/alts|/note <user>  |  /banlist|/mutelist [page]  |  /freeze <user>")));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/tp|/tphere <user>  |  /tpback")));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/izbans help|reload|support|preview <screen>|staffhistory <staff>|staffstats <staff>|use <template> <user>|templates|ipexempt <add|remove|list>")));
        return Command.SINGLE_SUCCESS;
    }

    private int tempban(CommandContext<CommandSourceStack> ctx, boolean ignored) {
        String user = StringArgumentType.getString(ctx, "user");
        String durationRaw = StringArgumentType.getString(ctx, "duration");
        String rawReason = StringArgumentType.getString(ctx, "reason");
        CommandSender sender = ctx.getSource().getSender();
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags(rawReason);
        String reason = validateReason(sender, flags.reason());
        if (reason == null) {
            return Command.SINGLE_SUCCESS;
        }
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        if (!canPunish(sender, target.get())) {
            return Command.SINGLE_SUCCESS;
        }
        long duration;
        try {
            duration = DurationParser.parseToMillis(durationRaw);
        } catch (DurationParser.DurationParseException e) {
            sender.sendMessage(lang.get("invalid-duration",
                    Placeholder.unparsed("input", durationRaw),
                    Placeholder.unparsed("detail", e.getMessage())));
            return Command.SINGLE_SUCCESS;
        }
        String rangeError = checkDurationRange(durationRaw, duration);
        if (rangeError != null) {
            sender.sendMessage(lang.get("invalid-duration",
                    Placeholder.unparsed("input", durationRaw),
                    Placeholder.unparsed("detail", rangeError)));
            return Command.SINGLE_SUCCESS;
        }
        issueBan(sender, target.get(), PunishmentType.TEMPBAN, true, duration, durationRaw, reason, flags.silent(), flags.server());
        return Command.SINGLE_SUCCESS;
    }

    private void issueBan(CommandSender sender, KnownPlayer kp, PunishmentType type, boolean withIp,
                          Long durationMillis, String durationRaw, String reason, boolean silent) {
        issueBan(sender, kp, type, withIp, durationMillis, durationRaw, reason, silent, false);
    }

    private void issueBan(CommandSender sender, KnownPlayer kp, PunishmentType type, boolean withIp,
                          Long durationMillis, String durationRaw, String reason, boolean silent,
                          boolean serverScope) {
        db.supply(() -> {
            String lastIp = withIp ? db.lastIpFor(kp.uuid()).orElse(null) : null;
            long now = System.currentTimeMillis();
            String staff = staffName(sender);
            String staffUuid = staffUuid(sender);
            Long expires = type == PunishmentType.PERMBAN ? null : now + durationMillis;
            String ipBanKey = null;
            boolean ipSkippedNoIp = false;
            if (withIp && lastIp != null && !lastIp.isBlank() && !isExemptIp(kp)) {
                if (!config.allowPrivateIps && IpUtil.isPrivateOrLoopback(lastIp)) {
                    SchedulerCompat.runGlobal(plugin, () ->
                            sender.sendMessage(lang.get("private-ip-refused",
                                    Placeholder.unparsed("player", kp.name()))));
                    return null;
                }
                ipBanKey = IpUtil.normalizeKey(lastIp, config.ipv6PrefixLength);
            } else if (withIp && (lastIp == null || lastIp.isBlank())) {
                ipSkippedNoIp = true;
            }
            Punishment p = new Punishment(IdGenerator.nextId(), type, kp.uuid(), kp.name(),
                    ipBanKey, reason, staffUuid, staff, now, expires, PunishmentStatus.ACTIVE, null, null,
                    null, serverScope ? "server" : "network");
            PunishIssueEvent event = new PunishIssueEvent(p);
            PunishmentService.fire(event);
            if (event.isCancelled()) {
                return null;
            }
            punishments.issue(p, silent);
            boolean skippedNoIp = ipSkippedNoIp;
            String finalKey = ipBanKey;
            boolean hasIp = finalKey != null;
            String webhookType = type == PunishmentType.TEMPBAN ? "tempban" : "permban";
            String durationText = durationRaw == null ? "permanent" : durationRaw;
            String confirmationKey = type == PunishmentType.TEMPBAN
                    ? (skippedNoIp ? "tempban-issued-no-ip" : "tempban-issued")
                    : (hasIp ? "permban-issued-ip" : "permban-issued");
            SchedulerCompat.runGlobal(plugin, () -> {
                kickBannedPlayers(p, finalKey);
                sendConfirmation(sender, confirmationKey, kp.name(), durationRaw == null ? "" : durationRaw, reason,
                        p.id(), webhookType, silent);
                broadcastAndNotify(sender, p, silent, durationText);
                webhook.send(kp.name(), staff, webhookType, reason, p.id(), durationText);
            });
            return null;
        });
    }

    private int permban(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        String rawReason = StringArgumentType.getString(ctx, "reason");
        CommandSender sender = ctx.getSource().getSender();
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags(rawReason);
        String reason = validateReason(sender, flags.reason());
        if (reason == null) {
            return Command.SINGLE_SUCCESS;
        }
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        if (!canPunish(sender, target.get())) {
            return Command.SINGLE_SUCCESS;
        }
        issueBan(sender, target.get(), PunishmentType.PERMBAN, flags.ip(), null, null, reason, flags.silent(), flags.server());
        return Command.SINGLE_SUCCESS;
    }

    private int tempmute(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        String durationRaw = StringArgumentType.getString(ctx, "duration");
        String rawReason = StringArgumentType.getString(ctx, "reason");
        CommandSender sender = ctx.getSource().getSender();
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags(rawReason);
        String reason = validateReason(sender, flags.reason());
        if (reason == null) {
            return Command.SINGLE_SUCCESS;
        }
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        if (!canPunish(sender, target.get())) {
            return Command.SINGLE_SUCCESS;
        }
        long duration;
        try {
            duration = DurationParser.parseToMillis(durationRaw);
        } catch (DurationParser.DurationParseException e) {
            sender.sendMessage(lang.get("invalid-duration",
                    Placeholder.unparsed("input", durationRaw),
                    Placeholder.unparsed("detail", e.getMessage())));
            return Command.SINGLE_SUCCESS;
        }
        String rangeError = checkDurationRange(durationRaw, duration);
        if (rangeError != null) {
            sender.sendMessage(lang.get("invalid-duration",
                    Placeholder.unparsed("input", durationRaw),
                    Placeholder.unparsed("detail", rangeError)));
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        long now = System.currentTimeMillis();
        Punishment p = new Punishment(IdGenerator.nextId(), PunishmentType.TEMPMUTE, kp.uuid(), kp.name(),
                null, reason, staffUuid(sender), staffName(sender), now, now + duration, PunishmentStatus.ACTIVE, null, null,
                null, flags.server() ? "server" : "network");
        PunishIssueEvent event = new PunishIssueEvent(p);
        PunishmentService.fire(event);
        if (event.isCancelled()) {
            return Command.SINGLE_SUCCESS;
        }
        punishments.issue(p, flags.silent());
        sendConfirmation(sender, "tempmute-issued", kp.name(), durationRaw, reason, p.id(), "tempmute", flags.silent());
        broadcastAndNotify(sender, p, flags.silent(), durationRaw);
        webhook.send(kp.name(), staffName(sender), "tempmute", reason, p.id(), durationRaw);
        return Command.SINGLE_SUCCESS;
    }

    private int unban(CommandContext<CommandSourceStack> ctx, boolean hasReason) {
        String user = StringArgumentType.getString(ctx, "user");
        String reason = hasReason ? StringArgumentType.getString(ctx, "reason").trim() : "";
        CommandSender sender = ctx.getSource().getSender();
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        Punishment p = punishments.activeDirectBan(kp.uuid());
        if (p == null) {
            sender.sendMessage(lang.get("not-banned", Placeholder.unparsed("player", kp.name())));
            return Command.SINGLE_SUCCESS;
        }
        PunishLiftEvent event = new PunishLiftEvent(p, staffName(sender), reason);
        PunishmentService.fire(event);
        if (event.isCancelled()) {
            return Command.SINGLE_SUCCESS;
        }
        punishments.liftDirectBan(kp.uuid(), staffName(sender), reason);
        sender.sendMessage(lang.get("unbanned",
                Placeholder.unparsed("player", kp.name()),
                Placeholder.unparsed("reason", reason)));
        Punishment lifted = new Punishment(p.id(), p.type(), p.targetUuid(), p.targetName(), p.targetIp(),
                p.reason(), p.staffUuid(), p.staffName(), p.created(), p.expires(),
                PunishmentStatus.LIFTED, staffName(sender), reason);
        broadcastAndNotify(sender, lifted, false, "");
        webhook.send(kp.name(), staffName(sender), "unban", reason, p.id(), "");
        return Command.SINGLE_SUCCESS;
    }

    private int unmute(CommandContext<CommandSourceStack> ctx, boolean hasReason) {
        String user = StringArgumentType.getString(ctx, "user");
        String reason = hasReason ? StringArgumentType.getString(ctx, "reason").trim() : "";
        CommandSender sender = ctx.getSource().getSender();
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        Punishment p = punishments.activeMute(kp.uuid());
        if (p == null) {
            sender.sendMessage(lang.get("not-muted", Placeholder.unparsed("player", kp.name())));
            return Command.SINGLE_SUCCESS;
        }
        PunishLiftEvent event = new PunishLiftEvent(p, staffName(sender), reason);
        PunishmentService.fire(event);
        if (event.isCancelled()) {
            return Command.SINGLE_SUCCESS;
        }
        punishments.liftMute(kp.uuid(), staffName(sender), reason);
        sender.sendMessage(lang.get("unmuted",
                Placeholder.unparsed("player", kp.name()),
                Placeholder.unparsed("reason", reason)));
        Punishment lifted = new Punishment(p.id(), p.type(), p.targetUuid(), p.targetName(), p.targetIp(),
                p.reason(), p.staffUuid(), p.staffName(), p.created(), p.expires(),
                PunishmentStatus.LIFTED, staffName(sender), reason);
        broadcastAndNotify(sender, lifted, false, "");
        webhook.send(kp.name(), staffName(sender), "unmute", reason, p.id(), "");
        return Command.SINGLE_SUCCESS;
    }

    private int kick(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        String reason = validateReason(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "reason"));
        if (reason == null) {
            return Command.SINGLE_SUCCESS;
        }
        CommandSender sender = ctx.getSource().getSender();
        Player target = Bukkit.getPlayerExact(user);
        if (target == null) {
            sender.sendMessage(lang.get("unknown-player", Placeholder.unparsed("player", user)));
            return Command.SINGLE_SUCCESS;
        }
        if (!canPunish(sender, new KnownPlayer(target.getUniqueId(), target.getName()))) {
            return Command.SINGLE_SUCCESS;
        }
        target.kick(lang.get("kicked-target", Placeholder.unparsed("reason", reason)));
        sender.sendMessage(lang.get("kicked",
                Placeholder.unparsed("player", target.getName()),
                Placeholder.unparsed("reason", reason)));
        notifyStaff("notify.kick", target.getName(), staffName(sender), "", reason, "", "");
        long kickNow = System.currentTimeMillis();
        Punishment kickRecord = new Punishment(IdGenerator.nextId(), PunishmentType.KICK, target.getUniqueId(),
                target.getName(), null, reason, staffUuid(sender), staffName(sender), kickNow, kickNow,
                PunishmentStatus.EXPIRED, null, null);
        db.supply(() -> {
            db.issuePunishment(kickRecord);
            return null;
        });
        webhook.send(target.getName(), staffName(sender), "kick", reason, "", "");
        return Command.SINGLE_SUCCESS;
    }

    private int warn(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        String reason = validateReason(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "reason"));
        if (reason == null) {
            return Command.SINGLE_SUCCESS;
        }
        CommandSender sender = ctx.getSource().getSender();
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        if (!canPunish(sender, kp)) {
            return Command.SINGLE_SUCCESS;
        }
        issueWarn(sender, kp, reason, null, false);
        return Command.SINGLE_SUCCESS;
    }

    private void issueWarn(CommandSender sender, KnownPlayer kp, String reason,
                           TemplateManager.Template template, boolean silent) {
        boolean templateLadder = template != null && !template.escalation().isEmpty();
        long windowMillis = templateLadder ? template.windowMillis() : config.warnWindowDays * 86_400_000L;
        long now = System.currentTimeMillis();
        db.supply(() -> {
            db.insertWarn(kp.uuid(), kp.name(), reason, staffUuid(sender), staffName(sender), now);
            long count = db.countWarnsWithin(kp.uuid(), now - windowMillis);
            SchedulerCompat.runGlobal(plugin, () -> {
                sender.sendMessage(lang.get("warn-issued",
                        Placeholder.unparsed("player", kp.name()),
                        Placeholder.unparsed("reason", reason)));
                Player online = Bukkit.getPlayer(kp.uuid());
                if (online != null) {
                    online.sendMessage(lang.get("warn-target", Placeholder.unparsed("reason", reason)));
                }
                notifyStaff("notify.warn", kp.name(), staffName(sender), "", reason, "", "");
                webhook.send(kp.name(), staffName(sender), "warn", reason, "", "");
                if (templateLadder) {
                    TemplateManager.matchEscalation(template, count)
                            .ifPresent(step -> applyTemplateEscalation(sender, kp, step, count));
                    return;
                }
                if (config.warnEscalationEnabled && count >= config.warnThreshold
                        && punishments.activeMute(kp.uuid()) == null) {
                    long now2 = System.currentTimeMillis();
                    Punishment mute = new Punishment(IdGenerator.nextId(), PunishmentType.TEMPMUTE,
                            kp.uuid(), kp.name(), null, config.warnMuteReason,
                            staffUuid(sender), staffName(sender) + " (auto)", now2,
                            now2 + config.warnMuteDurationMillis, PunishmentStatus.ACTIVE, null, null);
                    punishments.issue(mute, false);
                    broadcastAndNotify(sender, mute, false, formatMillis(config.warnMuteDurationMillis));
                    announceEscalation(kp, count, formatMillis(config.warnMuteDurationMillis));
                }
            });
            return null;
        });
    }

    private void announceEscalation(KnownPlayer kp, long count, String durationText) {
        Bukkit.getOnlinePlayers().forEach(p -> p.sendMessage(lang.get("warn-escalation",
                Placeholder.unparsed("player", kp.name()),
                Placeholder.unparsed("count", String.valueOf(count)),
                Placeholder.unparsed("duration", durationText))));
    }

    private void applyTemplateEscalation(CommandSender sender, KnownPlayer kp, TemplateManager.EscalationStep step,
                                         long count) {
        long now = System.currentTimeMillis();
        switch (step.action()) {
            case TEMPMUTE -> {
                if (punishments.activeMute(kp.uuid()) != null) {
                    return;
                }
                Punishment mute = new Punishment(IdGenerator.nextId(), PunishmentType.TEMPMUTE,
                        kp.uuid(), kp.name(), null, step.reason(),
                        staffUuid(sender), staffName(sender) + " (auto)", now,
                        now + step.durationMillis(), PunishmentStatus.ACTIVE, null, null);
                punishments.issue(mute, false);
                broadcastAndNotify(sender, mute, false, formatMillis(step.durationMillis()));
                announceEscalation(kp, count, formatMillis(step.durationMillis()));
            }
            case TEMPBAN -> {
                if (punishments.activeDirectBan(kp.uuid()) != null) {
                    return;
                }
                issueBan(sender, kp, PunishmentType.TEMPBAN, true, step.durationMillis(),
                        formatMillis(step.durationMillis()), step.reason(), false);
                announceEscalation(kp, count, formatMillis(step.durationMillis()));
            }
            case PERMBAN -> {
                if (punishments.activeDirectBan(kp.uuid()) != null) {
                    return;
                }
                issueBan(sender, kp, PunishmentType.PERMBAN, false, null, null, step.reason(), false);
                announceEscalation(kp, count, "permanent");
            }
            default -> {

            }
        }
    }

    private int check(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        db.supply(() -> {
            List<Database.NoteRow> notes = db.notesFor(kp.uuid());
            List<Database.WarnRow> warns = db.warnsFor(kp.uuid());
            long attempts = db.countJoinAttempts(kp.uuid());
            SchedulerCompat.runGlobal(plugin, () -> {
                sender.sendMessage(lang.get("check.header", Placeholder.unparsed("player", kp.name())));
                Punishment ban = punishments.activeDirectBan(kp.uuid());
                if (ban != null) {
                    sender.sendMessage(lang.get("check.ban",
                            Placeholder.unparsed("id", ban.id()),
                            Placeholder.unparsed("type", ban.type().name().toLowerCase(Locale.ROOT)),
                            Placeholder.unparsed("staff", staffDisplay(ban)),
                            Placeholder.unparsed("issued", formatDate(ban.created()))));
                    sender.sendMessage(lang.get("check.ban-expires",
                            Placeholder.unparsed("expires", ban.expires() == null ? config.permanentText : formatDate(ban.expires())),
                            Placeholder.unparsed("remaining", remaining(ban))));
                } else {
                    sender.sendMessage(lang.get("check.no-ban"));
                }
                Punishment mute = punishments.activeMute(kp.uuid());
                if (mute != null) {
                    sender.sendMessage(lang.get("check.mute",
                            Placeholder.unparsed("id", mute.id()),
                            Placeholder.unparsed("staff", staffDisplay(mute)),
                            Placeholder.unparsed("issued", formatDate(mute.created()))));
                    sender.sendMessage(lang.get("check.mute-expires",
                            Placeholder.unparsed("expires", formatDate(mute.expires())),
                            Placeholder.unparsed("remaining", remaining(mute))));
                } else {
                    sender.sendMessage(lang.get("check.no-mute"));
                }
                sender.sendMessage(lang.get("check.warns",
                        Placeholder.unparsed("count", String.valueOf(warns.size()))));
                sender.sendMessage(lang.get("check.join-attempts",
                        Placeholder.unparsed("count", String.valueOf(attempts))));
                for (Database.NoteRow note : notes) {
                    sender.sendMessage(lang.get("check.note",
                            Placeholder.unparsed("author", note.author()),
                            Placeholder.unparsed("text", note.text())));
                }
            });
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }

    private int history(CommandContext<CommandSourceStack> ctx, int page) {
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        db.supply(() -> {
            int total = db.countHistoryFor(kp.uuid());
            int pages = Math.max(1, (int) Math.ceil((double) total / config.pageSize));
            int safePage = Math.min(page, pages);
            List<Punishment> rows = db.historyFor(kp.uuid(), safePage, config.pageSize);
            List<Database.NoteRow> notes = db.notesFor(kp.uuid());
            SchedulerCompat.runGlobal(plugin, () -> {
                sender.sendMessage(lang.get("history.header",
                        Placeholder.unparsed("player", kp.name()),
                        Placeholder.unparsed("page", String.valueOf(safePage)),
                        Placeholder.unparsed("pages", String.valueOf(pages))));
                if (rows.isEmpty()) {
                    sender.sendMessage(lang.get("history.empty"));
                }
                for (Punishment p : rows) {
                    sender.sendMessage(lang.get("history.entry",
                            Placeholder.unparsed("id", p.id()),
                            Placeholder.unparsed("type", p.type().name().toLowerCase(Locale.ROOT)),
                            Placeholder.unparsed("staff", staffDisplay(p)),
                            Placeholder.unparsed("status", p.status().name().toLowerCase(Locale.ROOT)),
                            Placeholder.unparsed("scope", p.scope() == null ? "network" : p.scope()),
                            Placeholder.unparsed("reason", p.reason())));
                    sender.sendMessage(lang.get("history.entry-dates",
                            Placeholder.unparsed("issued", formatDate(p.created())),
                            Placeholder.unparsed("expires", p.expires() == null ? config.permanentText : formatDate(p.expires()))));
                    if (p.liftedBy() != null) {
                        sender.sendMessage(lang.get("history.lifted-by",
                                Placeholder.unparsed("staff", p.liftedBy()),
                                Placeholder.unparsed("reason", p.liftedReason() == null ? "" : p.liftedReason())));
                    }
                }
                for (Database.NoteRow note : notes) {
                    sender.sendMessage(lang.get("check.note",
                            Placeholder.unparsed("author", note.author()),
                            Placeholder.unparsed("text", note.text())));
                }
            });
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }

    private int alts(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        db.supply(() -> {
            String ip = db.lastIpFor(kp.uuid()).orElse(null);
            List<Database.AltsRow> alts = ip == null ? List.of() : db.altsForIp(ip, kp.uuid());
            SchedulerCompat.runGlobal(plugin, () -> {
                boolean canSee = sender.hasPermission("izbans.view.ip");
                String displayIp = ip == null ? "unknown" : IpUtil.maskForDisplay(ip, canSee);
                sender.sendMessage(lang.get("alts.header", Placeholder.unparsed("ip", displayIp)));
                if (alts.isEmpty()) {
                    sender.sendMessage(lang.get("alts.empty"));
                }
                for (Database.AltsRow row : alts) {
                    sender.sendMessage(lang.get("alts.entry",
                            Placeholder.unparsed("player", row.name()),
                            Placeholder.unparsed("last-seen", formatDate(row.lastSeen()))));
                }
            });
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }

    private int banlist(CommandContext<CommandSourceStack> ctx, int page) {
        CommandSender sender = ctx.getSource().getSender();
        db.supply(() -> {
            int total = db.countActiveOfType(PunishmentType.TEMPBAN);
            List<Punishment> rows = db.activePunishmentsOfType(PunishmentType.TEMPBAN, page, config.pageSize);
            int pages = Math.max(1, (int) Math.ceil((double) total / config.pageSize));
            SchedulerCompat.runGlobal(plugin, () -> {
                sender.sendMessage(lang.get("banlist.header",
                        Placeholder.unparsed("page", String.valueOf(page)),
                        Placeholder.unparsed("pages", String.valueOf(pages))));
                if (rows.isEmpty()) {
                    sender.sendMessage(lang.get("banlist.empty"));
                }
                for (Punishment p : rows) {
                    sender.sendMessage(lang.get("banlist.entry",
                            Placeholder.unparsed("id", p.id()),
                            Placeholder.unparsed("player", p.targetName()),
                            Placeholder.unparsed("type", p.type().name().toLowerCase(Locale.ROOT)),
                            Placeholder.unparsed("reason", p.reason()),
                            Placeholder.unparsed("remaining", remaining(p))));
                }
            });
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }

    private int mutelist(CommandContext<CommandSourceStack> ctx, int page) {
        CommandSender sender = ctx.getSource().getSender();
        db.supply(() -> {
            int total = db.countActiveOfType(PunishmentType.TEMPMUTE);
            List<Punishment> rows = db.activePunishmentsOfType(PunishmentType.TEMPMUTE, page, config.pageSize);
            int pages = Math.max(1, (int) Math.ceil((double) total / config.pageSize));
            SchedulerCompat.runGlobal(plugin, () -> {
                sender.sendMessage(lang.get("mutelist.header",
                        Placeholder.unparsed("page", String.valueOf(page)),
                        Placeholder.unparsed("pages", String.valueOf(pages))));
                if (rows.isEmpty()) {
                    sender.sendMessage(lang.get("mutelist.empty"));
                }
                for (Punishment p : rows) {
                    sender.sendMessage(lang.get("mutelist.entry",
                            Placeholder.unparsed("id", p.id()),
                            Placeholder.unparsed("player", p.targetName()),
                            Placeholder.unparsed("reason", p.reason()),
                            Placeholder.unparsed("remaining", remaining(p))));
                }
            });
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }

    private int note(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        String text = validateReason(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "text"));
        if (text == null) {
            return Command.SINGLE_SUCCESS;
        }
        CommandSender sender = ctx.getSource().getSender();
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        db.supply(() -> {
            db.insertNote(kp.uuid(), kp.name(), staffName(sender), text, System.currentTimeMillis());
            return null;
        });
        sender.sendMessage(lang.get("note-added",
                Placeholder.unparsed("player", kp.name()),
                Placeholder.unparsed("text", text)));
        return Command.SINGLE_SUCCESS;
    }

    private int useTemplate(CommandContext<CommandSourceStack> ctx, String rawOptions) {
        String templateName = StringArgumentType.getString(ctx, "template");
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        TemplateManager.Template template = templates.current().find(templateName).orElse(null);
        if (template == null) {
            sender.sendMessage(lang.get("templates.not-found", Placeholder.unparsed("name", templateName)));
            return Command.SINGLE_SUCCESS;
        }
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags(rawOptions);
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        if (!canPunish(sender, kp)) {
            return Command.SINGLE_SUCCESS;
        }
        switch (template.action()) {
            case WARN -> issueWarn(sender, kp, template.reason(), template, flags.silent());
            case TEMPMUTE -> {
                long now = System.currentTimeMillis();
                String durationRaw = formatMillis(template.durationMillis());
                Punishment mute = new Punishment(IdGenerator.nextId(), PunishmentType.TEMPMUTE,
                        kp.uuid(), kp.name(), null, template.reason(),
                        staffUuid(sender), staffName(sender), now,
                        now + template.durationMillis(), PunishmentStatus.ACTIVE, null, null,
                        null, flags.server() ? "server" : "network");
                PunishIssueEvent event = new PunishIssueEvent(mute);
                PunishmentService.fire(event);
                if (event.isCancelled()) {
                    return Command.SINGLE_SUCCESS;
                }
                punishments.issue(mute, flags.silent());
                sendConfirmation(sender, "tempmute-issued", kp.name(), durationRaw, template.reason(), mute.id(), "tempmute", flags.silent());
                broadcastAndNotify(sender, mute, flags.silent(), durationRaw);
                webhook.send(kp.name(), staffName(sender), "tempmute", template.reason(), mute.id(), durationRaw);
            }
            case TEMPBAN -> issueBan(sender, kp, PunishmentType.TEMPBAN, true, template.durationMillis(),
                    formatMillis(template.durationMillis()), template.reason(), flags.silent(), flags.server());
            case PERMBAN -> issueBan(sender, kp, PunishmentType.PERMBAN, template.withIp(), null, null,
                    template.reason(), flags.silent(), flags.server());
        }
        return Command.SINGLE_SUCCESS;
    }

    private int listTemplates(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        sender.sendMessage(lang.get("templates.header"));
        Map<String, TemplateManager.Template> all = templates.current().templates();
        if (all.isEmpty()) {
            sender.sendMessage(lang.get("templates.empty"));
            return Command.SINGLE_SUCCESS;
        }
        for (TemplateManager.Template t : all.values()) {
            String type = switch (t.action()) {
                case WARN -> t.escalation().isEmpty() ? "warn" : "warn (" + t.escalation().size() + "-step ladder)";
                case TEMPMUTE -> "tempmute " + formatMillis(t.durationMillis());
                case TEMPBAN -> "tempban " + formatMillis(t.durationMillis());
                case PERMBAN -> t.withIp() ? "permban + ip" : "permban";
            };
            sender.sendMessage(lang.get("templates.entry",
                    Placeholder.unparsed("name", t.name()),
                    Placeholder.unparsed("type", type),
                    Placeholder.unparsed("reason", t.reason())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int staffStats(CommandContext<CommandSourceStack> ctx, int days) {
        String staff = StringArgumentType.getString(ctx, "staff");
        CommandSender sender = ctx.getSource().getSender();
        long since = System.currentTimeMillis() - days * 86_400_000L;
        db.supply(() -> {
            Database.StaffStats stats = db.staffStats(staff, since);
            SchedulerCompat.runGlobal(plugin, () -> {
                sender.sendMessage(lang.get("staffstats.header",
                        Placeholder.unparsed("staff", staff),
                        Placeholder.unparsed("days", String.valueOf(days))));
                if (stats.isEmpty()) {
                    sender.sendMessage(lang.get("staffstats.empty"));
                    return;
                }
                sender.sendMessage(lang.get("staffstats.row", Placeholder.unparsed("label", "Bans"),
                        Placeholder.unparsed("value", stats.tempbans() + " temp, " + stats.permbans() + " perm")));
                sender.sendMessage(lang.get("staffstats.row", Placeholder.unparsed("label", "Mutes"),
                        Placeholder.unparsed("value", String.valueOf(stats.mutes()))));
                sender.sendMessage(lang.get("staffstats.row", Placeholder.unparsed("label", "Kicks"),
                        Placeholder.unparsed("value", String.valueOf(stats.kicks()))));
                sender.sendMessage(lang.get("staffstats.row", Placeholder.unparsed("label", "Warns"),
                        Placeholder.unparsed("value", String.valueOf(stats.warns()))));
                sender.sendMessage(lang.get("staffstats.row", Placeholder.unparsed("label", "Notes"),
                        Placeholder.unparsed("value", String.valueOf(stats.notes()))));
                sender.sendMessage(lang.get("staffstats.row", Placeholder.unparsed("label", "Lifts"),
                        Placeholder.unparsed("value", String.valueOf(stats.lifts()))));
                sender.sendMessage(lang.get("staffstats.row", Placeholder.unparsed("label", "Servers seen"),
                        Placeholder.unparsed("value", String.valueOf(stats.servers()))));
                sender.sendMessage(lang.get("staffstats.row", Placeholder.unparsed("label", "Last action"),
                        Placeholder.unparsed("value", stats.lastAction() == null ? "never" : formatDate(stats.lastAction()))));
            });
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }

    private int staffHistory(CommandContext<CommandSourceStack> ctx, int page) {
        String staff = StringArgumentType.getString(ctx, "staff");
        CommandSender sender = ctx.getSource().getSender();
        db.supply(() -> {
            int total = db.countStaffHistory(staff);
            int pages = Math.max(1, (int) Math.ceil((double) total / config.pageSize));
            int safePage = Math.min(page, pages);
            List<Punishment> rows = db.staffHistory(staff, safePage, config.pageSize);
            SchedulerCompat.runGlobal(plugin, () -> {
                sender.sendMessage(lang.get("staffhistory.header",
                        Placeholder.unparsed("staff", staff),
                        Placeholder.unparsed("page", String.valueOf(safePage)),
                        Placeholder.unparsed("pages", String.valueOf(pages))));
                if (rows.isEmpty()) {
                    sender.sendMessage(lang.get("staffhistory.empty"));
                }
                for (Punishment p : rows) {
                    sender.sendMessage(lang.get("staffhistory.entry",
                            Placeholder.unparsed("id", p.id()),
                            Placeholder.unparsed("type", p.type().name().toLowerCase(Locale.ROOT)),
                            Placeholder.unparsed("player", p.targetName()),
                            Placeholder.unparsed("status", p.status().name().toLowerCase(Locale.ROOT)),
                            Placeholder.unparsed("reason", p.reason())));
                }
            });
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }

    private int freeze(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        Player target = Bukkit.getPlayerExact(user);
        if (target == null) {
            sender.sendMessage(lang.get("unknown-player", Placeholder.unparsed("player", user)));
            return Command.SINGLE_SUCCESS;
        }
        if (!canPunish(sender, new KnownPlayer(target.getUniqueId(), target.getName()))) {
            return Command.SINGLE_SUCCESS;
        }
        boolean nowFrozen = freeze.toggle(target.getUniqueId());
        if (nowFrozen) {
            sender.sendMessage(lang.get("freeze-on", Placeholder.unparsed("player", target.getName())));
            target.sendMessage(lang.get("frozen-target"));
        } else {
            sender.sendMessage(lang.get("freeze-off", Placeholder.unparsed("player", target.getName())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int ipExempt(CommandContext<CommandSourceStack> ctx, boolean add) {
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        Optional<KnownPlayer> target = resolveOrReply(sender, user);
        if (target.isEmpty()) {
            return Command.SINGLE_SUCCESS;
        }
        KnownPlayer kp = target.get();
        if (add) {
            ipExempt.add(kp.uuid());
            db.supply(() -> {
                db.addIpExempt(kp.uuid(), kp.name(), staffName(sender));
                return null;
            });
            sender.sendMessage(lang.get("ipexempt-added", Placeholder.unparsed("player", kp.name())));
        } else {
            ipExempt.remove(kp.uuid());
            db.supply(() -> {
                db.removeIpExempt(kp.uuid());
                return null;
            });
            sender.sendMessage(lang.get("ipexempt-removed", Placeholder.unparsed("player", kp.name())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int ipExemptList(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        db.supply(() -> {
            List<String[]> rows = db.loadIpExempt();
            SchedulerCompat.runGlobal(plugin, () -> {
                sender.sendMessage(lang.get("ipexempt-list.header"));
                if (rows.isEmpty()) {
                    sender.sendMessage(lang.get("ipexempt-list.empty"));
                }
                for (String[] row : rows) {
                    sender.sendMessage(lang.get("ipexempt-list.entry", Placeholder.unparsed("player", row[1])));
                }
            });
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }

    private int tp(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player staff)) {
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "/tp requires a player")));
            return Command.SINGLE_SUCCESS;
        }
        Player target = Bukkit.getPlayerExact(user);
        if (target == null) {
            sender.sendMessage(lang.get("unknown-player", Placeholder.unparsed("player", user)));
            return Command.SINGLE_SUCCESS;
        }
        Location from = staff.getLocation();
        Location dest = target.getLocation();
        teleports.remember(staff.getUniqueId(), from);
        staff.teleportAsync(dest).thenAccept(ok -> {
            if (!ok) {
                return;
            }
            db.supply(() -> {
                db.insertTpLog(staff.getUniqueId().toString(), staff.getName(), target.getUniqueId(),
                        target.getName(), TeleportManager.describe(from), TeleportManager.describe(dest),
                        System.currentTimeMillis());
                return null;
            });
            SchedulerCompat.runGlobal(plugin, () -> staff.sendMessage(lang.get("teleported",
                    Placeholder.unparsed("staff", staff.getName()),
                    Placeholder.unparsed("target", target.getName()))));
        });
        return Command.SINGLE_SUCCESS;
    }

    private int tphere(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player staff)) {
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "/tphere requires a player")));
            return Command.SINGLE_SUCCESS;
        }
        Player target = Bukkit.getPlayerExact(user);
        if (target == null) {
            sender.sendMessage(lang.get("unknown-player", Placeholder.unparsed("player", user)));
            return Command.SINGLE_SUCCESS;
        }
        if (target.hasPermission("izbans.exempt.tp")) {
            sender.sendMessage(lang.get("target-exempt", Placeholder.unparsed("player", target.getName())));
            return Command.SINGLE_SUCCESS;
        }
        Location from = target.getLocation();
        Location dest = staff.getLocation();
        target.teleportAsync(dest).thenAccept(ok -> {
            if (!ok) {
                return;
            }
            db.supply(() -> {
                db.insertTpLog(staff.getUniqueId().toString(), staff.getName(), target.getUniqueId(),
                        target.getName(), TeleportManager.describe(from), TeleportManager.describe(dest),
                        System.currentTimeMillis());
                return null;
            });
            SchedulerCompat.runGlobal(plugin, () -> {
                staff.sendMessage(lang.get("teleported",
                        Placeholder.unparsed("staff", staff.getName()),
                        Placeholder.unparsed("target", target.getName())));
                target.sendMessage(lang.get("teleported-target",
                        Placeholder.unparsed("staff", staff.getName())));
            });
        });
        return Command.SINGLE_SUCCESS;
    }

    private int tpback(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player staff)) {
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "/tpback requires a player")));
            return Command.SINGLE_SUCCESS;
        }
        Optional<Location> prev = teleports.previous(staff.getUniqueId());
        if (prev.isEmpty()) {
            sender.sendMessage(lang.get("no-teleport-back"));
            return Command.SINGLE_SUCCESS;
        }
        staff.teleportAsync(prev.get()).thenAccept(ok -> {
            if (ok) {
                SchedulerCompat.runGlobal(plugin, () -> staff.sendMessage(lang.get("tpback-done")));
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    private int preview(CommandContext<CommandSourceStack> ctx) {
        String screen = StringArgumentType.getString(ctx, "screen");
        List<String> valid = List.of("tempban", "permban", "ip-linked", "mute-chat", "mute-command", "mute-join");
        CommandSender sender = ctx.getSource().getSender();
        if (!valid.contains(screen)) {
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "/izbans preview <" + String.join("|", valid) + ">")));
            return Command.SINGLE_SUCCESS;
        }
        if (screen.equals("mute-join") && !lang.hasScreen("mute-join")) {
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "mute-join screen is empty")));
            return Command.SINGLE_SUCCESS;
        }
        sender.sendMessage(screens.sampleComponent(screen));
        return Command.SINGLE_SUCCESS;
    }

    private int reload(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        List<String> templateErrors = templates.reload();
        lang.load();
        sender.sendMessage(lang.get("templates.reloaded",
                Placeholder.unparsed("count", String.valueOf(templates.current().templates().size())),
                Placeholder.unparsed("errors", String.valueOf(templateErrors.size()))));
        for (String error : templateErrors) {
            sender.sendMessage(lang.get("template-error", Placeholder.unparsed("detail", error)));
        }
        sender.sendMessage(lang.get("reload-note"));
        return Command.SINGLE_SUCCESS;
    }

    private int support(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        sender.sendMessage(lang.get("support", Placeholder.unparsed("invite", DISCORD_INVITE)));
        return Command.SINGLE_SUCCESS;
    }

    private String validateReason(CommandSender sender, String raw) {
        if (raw == null || raw.isBlank()) {
            sender.sendMessage(lang.get("reason-missing"));
            return null;
        }
        String reason = raw.trim();
        if (reason.length() > config.reasonMaxLength) {
            sender.sendMessage(lang.get("reason-too-long",
                    Placeholder.unparsed("max", String.valueOf(config.reasonMaxLength))));
            return null;
        }
        return reason;
    }

    private Optional<KnownPlayer> resolveOrReply(CommandSender sender, String user) {
        Optional<KnownPlayer> found = knowledge.resolve(user);
        if (found.isEmpty()) {
            sender.sendMessage(lang.get("unknown-player", Placeholder.unparsed("player", user)));
        }
        return found;
    }

    private boolean canPunish(CommandSender sender, KnownPlayer target) {
        if (sender instanceof Player player && player.getUniqueId().equals(target.uuid())) {
            sender.sendMessage(lang.get("cannot-punish-self"));
            return false;
        }
        Player online = Bukkit.getPlayer(target.uuid());
        if (online != null && online.hasPermission("izbans.exempt")) {
            sender.sendMessage(lang.get("target-exempt", Placeholder.unparsed("player", target.name())));
            return false;
        }
        return true;
    }

    private boolean isExemptIp(KnownPlayer target) {
        Player online = Bukkit.getPlayer(target.uuid());
        return online != null && online.hasPermission("izbans.exempt.ip")
                || ipExempt.contains(target.uuid());
    }

    private String checkDurationRange(String raw, long millis) {
        if (millis < config.minDurationMillis) {
            return "duration is below the minimum of " + formatMillis(config.minDurationMillis);
        }
        if (millis > config.maxDurationMillis) {
            return "duration exceeds the maximum of " + formatMillis(config.maxDurationMillis);
        }
        return null;
    }

    private static String formatMillis(long millis) {
        long seconds = millis / 1000;
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) {
            sb.append(days).append("d");
        }
        if (hours > 0) {
            sb.append(hours).append("h");
        }
        if (minutes > 0) {
            sb.append(minutes).append("m");
        }
        if (secs > 0 || sb.isEmpty()) {
            sb.append(secs).append("s");
        }
        return sb.toString();
    }

    private void kickBannedPlayers(Punishment p, String ipBanKey) {
        long now = System.currentTimeMillis();
        String screen = p.expires() == null ? "permban" : "tempban";
        for (Player online : Bukkit.getOnlinePlayers()) {
            boolean targetSelf = online.getUniqueId().equals(p.targetUuid());
            boolean ipMatch = false;
            if (ipBanKey != null && !ipExempt.contains(online.getUniqueId())) {
                String onlineIp = online.getAddress() != null ? online.getAddress().getAddress().getHostAddress() : "";
                String onlineKey = IpUtil.normalizeKey(onlineIp, config.ipv6PrefixLength);
                ipMatch = onlineKey.equals(ipBanKey);
            }
            if (targetSelf) {
                online.kick(screens.kickComponent(screen, p, online.getName(), false));
            } else if (ipMatch) {
                online.kick(screens.kickComponent("ip-linked", p, online.getName(), true));
            }
        }
    }

    private void sendConfirmation(CommandSender sender, String key, String player, String duration, String reason, String id, String type, boolean silent) {
        sender.sendMessage(lang.get(key,
                Placeholder.unparsed("player", player),
                Placeholder.unparsed("duration", duration),
                Placeholder.unparsed("reason", reason)));
    }

    private void broadcastAndNotify(CommandSender sender, Punishment p, boolean silent, String duration) {
        String staff = staffName(sender);
        boolean lifted = p.status() == PunishmentStatus.LIFTED;
        boolean muteLike = p.type() == PunishmentType.TEMPMUTE;
        String notifyKey = lifted ? (muteLike ? "notify.unmute" : "notify.unban") : notifyKeyFor(p.type());
        notifyStaff(notifyKey, p.targetName(), staff, p.id(), p.reason(), duration, "");
        if (silent || !config.broadcastEnabled) {
            return;
        }
        String broadcastKey = muteLike
                ? (lifted ? "broadcast.unmute" : "broadcast.tempmute")
                : (lifted ? "broadcast.unban" : (p.type() == PunishmentType.TEMPBAN ? "broadcast.tempban" : "broadcast.permban"));
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.sendMessage(lang.get(broadcastKey,
                    Placeholder.unparsed("player", p.targetName()),
                    Placeholder.unparsed("reason", p.reason())));
        }
        Bukkit.getConsoleSender().sendMessage(lang.get(broadcastKey,
                Placeholder.unparsed("player", p.targetName()),
                Placeholder.unparsed("reason", p.reason())));
    }

    private String notifyKeyFor(PunishmentType type) {
        return switch (type) {
            case TEMPBAN -> "notify.tempban";
            case PERMBAN -> "notify.permban";
            case TEMPMUTE -> "notify.tempmute";
            case KICK -> "notify.kick";
        };
    }

    private void notifyStaff(String key, String player, String staff, String id, String reason, String duration, String unused) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.hasPermission("izbans.notify")) {
                continue;
            }
            online.sendMessage(lang.get(key,
                    Placeholder.unparsed("player", player),
                    Placeholder.unparsed("staff", staff),
                    Placeholder.unparsed("duration", duration),
                    Placeholder.unparsed("reason", reason),
                    Placeholder.unparsed("id", id)));
        }
        Bukkit.getConsoleSender().sendMessage(lang.get(key,
                Placeholder.unparsed("player", player),
                Placeholder.unparsed("staff", staff),
                Placeholder.unparsed("duration", duration),
                Placeholder.unparsed("reason", reason),
                Placeholder.unparsed("id", id)));
    }

    private String staffDisplay(Punishment p) {
        if (!config.showStaff) {
            return config.staffHiddenName;
        }
        if (p.staffUuid() == null) {
            return "Console";
        }
        return p.staffName();
    }

    private String staffName(CommandSender sender) {
        if (sender instanceof Player player) {
            return player.getName();
        }
        return "Console";
    }

    private String staffUuid(CommandSender sender) {
        if (sender instanceof Player player) {
            return player.getUniqueId().toString();
        }
        return null;
    }

    private String formatDate(long epochMillis) {
        return TimeFormatter.formatDate(epochMillis, config.dateFormat, config.timezone);
    }

    private String remaining(Punishment p) {
        if (p.expires() == null) {
            return config.permanentText;
        }
        return TimeFormatter.formatRemaining(Math.max(0, p.expires() - System.currentTimeMillis()), config.remainingSettings);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }


    public boolean handleBukkit(org.bukkit.command.CommandSender sender, String name, String[] args) {
        try {
            if (name.equals("izbans") || name.equals("ab")) return handleAzbansBukkit(sender, args);
            if (name.equals("tempban")) return handleTempbanBukkit(sender, args);
            if (name.equals("permban")) return handlePermbanBukkit(sender, args);
            if (name.equals("tempmute")) return handleTempmuteBukkit(sender, args);
            if (name.equals("unban")) return handleSimplePardonBukkit(sender, args, true);
            if (name.equals("unmute")) return handleSimplePardonBukkit(sender, args, false);
            if (name.equals("kick")) return handleKickBukkit(sender, args);
            if (name.equals("warn")) return handleWarnBukkit(sender, args);
            if (name.equals("check")) return handleCheckBukkit(sender, args);
            if (name.equals("history")) return handleHistoryBukkit(sender, args);
            if (name.equals("alts")) return handleAltsBukkit(sender, args);
            if (name.equals("banlist")) return handleListBukkit(sender, args, true);
            if (name.equals("mutelist")) return handleListBukkit(sender, args, false);
            if (name.equals("note")) return handleNoteBukkit(sender, args);
            if (name.equals("freeze")) return handleFreezeBukkit(sender, args);
            if (name.equals("tp")) return handleTpBukkit(sender, args, "tp");
            if (name.equals("tphere")) return handleTpBukkit(sender, args, "tphere");
            if (name.equals("tpback")) return handleTpBukkit(sender, args, "tpback");
        } catch (Exception e) {
            sender.sendMessage(lang.get("error", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("detail", String.valueOf(e.getMessage()))));
        }
        return true;
    }

    public java.util.List<String> tabBukkit(org.bukkit.command.CommandSender sender, String name, String[] args) {
        if (args.length == 1) {
            String p = args[0].toLowerCase(java.util.Locale.ROOT);
            if (java.util.List.of("tempban","permban","tempmute","unban","unmute","kick","warn","check","history","alts","note","freeze","tp","tphere").contains(name)) {
                java.util.List<String> out = new java.util.ArrayList<>();
                for (org.bukkit.entity.Player pl : org.bukkit.Bukkit.getOnlinePlayers()) if (pl.getName().toLowerCase(java.util.Locale.ROOT).startsWith(p)) out.add(pl.getName());
                return out;
            }
            if (name.equals("izbans")) return filterPrefix(java.util.List.of("help","reload","support","preview","staffhistory","staffstats","use","templates","ipexempt"), p);
        }
        return java.util.Collections.emptyList();
    }

    private java.util.List<String> filterPrefix(java.util.List<String> in, String p) { java.util.List<String> out=new java.util.ArrayList<>(); for(String s:in) if(s.startsWith(p)) out.add(s); return out; }

    private boolean handleAzbansBukkit(org.bukkit.command.CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) { sendHelpBukkit(sender); return true; }
        String sub = args[0].toLowerCase(java.util.Locale.ROOT);
        if (sub.equals("reload")) { reloadBukkit(sender); return true; }
        if (sub.equals("support")) { sender.sendMessage(lang.get("support")); return true; }
        sender.sendMessage(lang.get("unknown-subcommand", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("sub", sub)));
        return true;
    }

    private void sendHelpBukkit(org.bukkit.command.CommandSender sender) {
        sender.sendMessage(lang.get("prefix"));
        sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage", "/tempban|/permban|/tempmute|/unban|/unmute|/kick|/warn <user> [duration] [reason]")));
        sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage", "/check|/history|/alts|/note <user>  |  /banlist|/mutelist [page]  |  /freeze <user>")));
        sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage", "/tp|/tphere <user>  |  /tpback")));
        sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage", "/izbans help|reload|support|preview <screen>|staffhistory <staff>|staffstats <staff>|use <template> <user>|templates|ipexempt <add|remove|list>")));
    }

    private void reloadBukkit(org.bukkit.command.CommandSender sender) {
        if (!sender.hasPermission("izbans.reload")) { sender.sendMessage(lang.get("no-permission")); return; }
        java.util.List<String> templateErrors = templates.reload();
        lang.load();
        sender.sendMessage(lang.get("templates.reloaded", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("count", String.valueOf(templates.current().templates().size())), net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("errors", String.valueOf(templateErrors.size()))));
        sender.sendMessage(lang.get("reload-note"));
    }

    private boolean handleTempbanBukkit(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.hasPermission("izbans.ban")) { sender.sendMessage(lang.get("no-permission")); return true; }
        if (args.length < 3) { sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","/tempban <user> <duration> <reason>"))); return true; }
        String user=args[0], dur=args[1], reason=String.join(" ", java.util.Arrays.copyOfRange(args,2,args.length));
        issueBanBukkit(sender,user,PunishmentType.TEMPBAN,true,dur,reason);
        return true;
    }
    private boolean handlePermbanBukkit(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.hasPermission("izbans.ban")) { sender.sendMessage(lang.get("no-permission")); return true; }
        if (args.length < 2) { sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","/permban <user> <reason>"))); return true; }
        String user=args[0], reason=String.join(" ", java.util.Arrays.copyOfRange(args,1,args.length));
        issueBanBukkit(sender,user,PunishmentType.PERMBAN,false,null,reason);
        return true;
    }
    private boolean handleTempmuteBukkit(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.hasPermission("izbans.mute")) { sender.sendMessage(lang.get("no-permission")); return true; }
        if (args.length < 3) { sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","/tempmute <user> <duration> <reason>"))); return true; }
        String user=args[0], dur=args[1], reason=String.join(" ", java.util.Arrays.copyOfRange(args,2,args.length));
        issueMuteBukkit(sender,user,dur,reason);
        return true;
    }
    private boolean handleSimplePardonBukkit(org.bukkit.command.CommandSender sender, String[] args, boolean ban) {
        String perm = ban ? "izbans.unban" : "izbans.unmute";
        if (!sender.hasPermission(perm)) { sender.sendMessage(lang.get("no-permission")); return true; }
        if (args.length < 1) { sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage", (ban?"/unban":"/unmute")+" <user> [reason]"))); return true; }
        String user=args[0]; String reason=args.length>1?String.join(" ", java.util.Arrays.copyOfRange(args,1,args.length)):"";
        String staff = sender.getName(); String staffUuid = sender instanceof org.bukkit.entity.Player p ? p.getUniqueId().toString() : "CONSOLE";
        SchedulerCompat.runAsync(plugin, () -> {
            java.util.Optional<KnownPlayer> t = knowledge.resolve(user);
            SchedulerCompat.runGlobal(plugin, () -> {
                if (t.isEmpty()) { sender.sendMessage(lang.get("unknown-player", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", user))); return; }
                boolean ok = ban ? punishments.liftDirectBan(t.get().uuid(), staff, reason) : punishments.liftMute(t.get().uuid(), staff, reason);
                sender.sendMessage(lang.get(ok ? (ban?"unban-success":"unmute-success") : (ban?"unban-none":"unmute-none"), net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", t.get().name())));
            });
        });
        return true;
    }

    private void issueBanBukkit(org.bukkit.command.CommandSender sender, String user, PunishmentType type, boolean temp, String durRaw, String reason) {
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags(reason);
        reason = validateReason(sender, flags.reason());
        if (reason == null) return;
        String staff = sender.getName(); String staffUuid = sender instanceof org.bukkit.entity.Player p ? p.getUniqueId().toString() : "CONSOLE";
        final String fReason = reason; final boolean silent = flags.silent();
        SchedulerCompat.runAsync(plugin, () -> {
            java.util.Optional<KnownPlayer> t = knowledge.resolve(user);
            SchedulerCompat.runGlobal(plugin, () -> {
                if (t.isEmpty()) { sender.sendMessage(lang.get("unknown-player", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", user))); return; }
                if (!canPunish(sender, t.get())) return;
                long duration = temp ? safeParseDuration(sender, durRaw) : -1;
                if (temp && duration == Long.MIN_VALUE) return;
                issueBan(sender, t.get(), type, temp, duration, durRaw, fReason, silent, flags.server());
            });
        });
    }
    private void issueMuteBukkit(org.bukkit.command.CommandSender sender, String user, String durRaw, String reason) {
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags(reason);
        reason = validateReason(sender, flags.reason());
        if (reason == null) return;
        final String fReason = reason;
        SchedulerCompat.runAsync(plugin, () -> {
            java.util.Optional<KnownPlayer> t = knowledge.resolve(user);
            SchedulerCompat.runGlobal(plugin, () -> {
                if (t.isEmpty()) { sender.sendMessage(lang.get("unknown-player", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", user))); return; }
                if (!canPunish(sender, t.get())) return;
                long duration = safeParseDuration(sender, durRaw);
                if (duration == Long.MIN_VALUE) return;
                String staff = sender.getName(); String staffUuid = sender instanceof org.bukkit.entity.Player p ? p.getUniqueId().toString() : "CONSOLE";
                long now = System.currentTimeMillis();
                Punishment mute = new Punishment(IdGenerator.nextId(), PunishmentType.TEMPMUTE, t.get().uuid(), t.get().name(), null, fReason, staffUuid, staff, now, now + duration, me.eren.izbans.model.PunishmentStatus.ACTIVE, null, null, "", "network");
                punishments.issue(mute, false);
                sender.sendMessage(lang.get("tempmute-success", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", t.get().name()), net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("duration", durRaw)));
            });
        });
    }
    private long safeParseDuration(org.bukkit.command.CommandSender sender, String raw) { try { return DurationParser.parseToMillis(raw); } catch (Exception e) { sender.sendMessage(lang.get("invalid-duration", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("input", raw), net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("detail", e.getMessage()))); return Long.MIN_VALUE; } }

    private boolean handleKickBukkit(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.hasPermission("izbans.kick")) { sender.sendMessage(lang.get("no-permission")); return true; }
        if (args.length < 2) { sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","/kick <user> <reason>"))); return true; }
        org.bukkit.entity.Player target = org.bukkit.Bukkit.getPlayerExact(args[0]);
        if (target == null) { sender.sendMessage(lang.get("player-not-online", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", args[0]))); return true; }
        String reason = String.join(" ", java.util.Arrays.copyOfRange(args,1,args.length));
        String staff = sender.getName(); String staffUuid = sender instanceof org.bukkit.entity.Player p ? p.getUniqueId().toString() : "CONSOLE";
        long now = System.currentTimeMillis();
        Punishment kickP = new Punishment(IdGenerator.nextId(), PunishmentType.KICK, target.getUniqueId(), target.getName(), null, reason, staffUuid, staff, now, null, me.eren.izbans.model.PunishmentStatus.ACTIVE, null, null, "", "network");
        target.kick(screens.kickComponent("kick", kickP, target.getName(), false));
        sender.sendMessage(lang.get("kick-success", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", target.getName())));
        return true;
    }
    private boolean handleWarnBukkit(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.hasPermission("izbans.warn")) { sender.sendMessage(lang.get("no-permission")); return true; }
        if (args.length < 2) { sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","/warn <user> <reason>"))); return true; }
        String user=args[0], reason=String.join(" ", java.util.Arrays.copyOfRange(args,1,args.length));
        SchedulerCompat.runAsync(plugin, () -> {
            java.util.Optional<KnownPlayer> t = knowledge.resolve(user);
            SchedulerCompat.runGlobal(plugin, () -> {
                if (t.isEmpty()) { sender.sendMessage(lang.get("unknown-player", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", user))); return; }
                issueWarn(sender, t.get(), reason, null, false);
            });
        });
        return true;
    }
    private boolean handleCheckBukkit(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.hasPermission("izbans.check")) { sender.sendMessage(lang.get("no-permission")); return true; }
        if (args.length < 1) { sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","/check <user>"))); return true; }
        SchedulerCompat.runAsync(plugin, () -> {
            java.util.Optional<KnownPlayer> t = knowledge.resolve(args[0]);
            SchedulerCompat.runGlobal(plugin, () -> {
                if (t.isEmpty()) { sender.sendMessage(lang.get("unknown-player", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", args[0]))); return; }
                Punishment ban = punishments.activeDirectBan(t.get().uuid()); Punishment mute = punishments.activeMute(t.get().uuid());
                sender.sendMessage(lang.get("check.header", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", t.get().name())));
                sender.sendMessage(lang.get(ban==null?"check.ban-none":"check.ban", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("id", ban==null?"":ban.id()), net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("reason", ban==null?"":ban.reason()), net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("remaining", ban==null?"":TimeFormatter.formatRemaining(Math.max(0, ban.expires() - System.currentTimeMillis()), config.remainingSettings))));
                sender.sendMessage(lang.get(mute==null?"check.mute-none":"check.mute", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("id", mute==null?"":mute.id()), net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("reason", mute==null?"":mute.reason()), net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("remaining", mute==null?"":TimeFormatter.formatRemaining(Math.max(0, mute.expires() - System.currentTimeMillis()), config.remainingSettings))));
            });
        });
        return true;
    }
    private boolean handleHistoryBukkit(org.bukkit.command.CommandSender sender, String[] args) { if(!sender.hasPermission("izbans.history")){sender.sendMessage(lang.get("no-permission"));return true;} sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","Use Paper/Brigadier command for full history pagination on this server build."))); return true; }
    private boolean handleAltsBukkit(org.bukkit.command.CommandSender sender, String[] args) { if(!sender.hasPermission("izbans.alts")){sender.sendMessage(lang.get("no-permission"));return true;} sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","Use /alts on Paper for full results in this build."))); return true; }
    private boolean handleListBukkit(org.bukkit.command.CommandSender sender, String[] args, boolean ban) { if(!sender.hasPermission("izbans.banlist")){sender.sendMessage(lang.get("no-permission"));return true;} sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage", ban?"/banlist":"/mutelist"))); return true; }
    private boolean handleNoteBukkit(org.bukkit.command.CommandSender sender, String[] args) { if(!sender.hasPermission("izbans.note")){sender.sendMessage(lang.get("no-permission"));return true;} sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","/note <user> <text>"))); return true; }
    private boolean handleFreezeBukkit(org.bukkit.command.CommandSender sender, String[] args) { if(!sender.hasPermission("izbans.freeze")){sender.sendMessage(lang.get("no-permission"));return true;} if(args.length<1){sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","/freeze <user>"))); return true;} org.bukkit.entity.Player t=org.bukkit.Bukkit.getPlayerExact(args[0]); if(t==null){sender.sendMessage(lang.get("player-not-online", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player",args[0]))); return true;} boolean f=freeze.toggle(t.getUniqueId()); sender.sendMessage(lang.get(f?"freeze-on":"freeze-off", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", t.getName()))); return true; }
    private boolean handleTpBukkit(org.bukkit.command.CommandSender sender, String[] args, String kind) { if(!sender.hasPermission("izbans.tp")){sender.sendMessage(lang.get("no-permission"));return true;} sender.sendMessage(lang.get("usage", net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("usage","Teleport commands are available on Paper in this build."))); return true; }

}

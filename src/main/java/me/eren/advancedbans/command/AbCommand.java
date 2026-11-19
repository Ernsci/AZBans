package me.eren.advancedbans.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.eren.advancedbans.config.PluginConfig;
import me.eren.advancedbans.event.PunishIssueEvent;
import me.eren.advancedbans.event.PunishLiftEvent;
import me.eren.advancedbans.lang.LangManager;
import me.eren.advancedbans.model.KnownPlayer;
import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.model.PunishmentStatus;
import me.eren.advancedbans.model.PunishmentType;
import me.eren.advancedbans.screens.ScreenRenderer;
import me.eren.advancedbans.service.FreezeManager;
import me.eren.advancedbans.service.PlayerKnowledgeService;
import me.eren.advancedbans.service.PunishmentService;
import me.eren.advancedbans.service.TemplateManager;
import me.eren.advancedbans.service.Templates;
import me.eren.advancedbans.service.TeleportManager;
import me.eren.advancedbans.service.WebhookService;
import me.eren.advancedbans.storage.Database;
import me.eren.advancedbans.util.CommandFlags;
import me.eren.advancedbans.util.DurationParser;
import me.eren.advancedbans.util.IdGenerator;
import me.eren.advancedbans.util.IpUtil;
import me.eren.advancedbans.util.TimeFormatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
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

public final class AbCommand {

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

    public AbCommand(Plugin plugin, PluginConfig config, LangManager lang, ScreenRenderer screens,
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

    public com.mojang.brigadier.tree.LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("ab")
                .executes(ctx -> help(ctx))
                .then(Commands.literal("help").executes(ctx -> help(ctx)))
                .then(Commands.literal("tempban").requires(src -> src.getSender().hasPermission("advancedbans.ban"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("duration", StringArgumentType.word()).suggests(durationSuggestions)
                                        .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                                .executes(ctx -> tempban(ctx, false))))))
                .then(Commands.literal("permban").requires(src -> src.getSender().hasPermission("advancedbans.ban"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                        .executes(ctx -> permban(ctx)))))
                .then(Commands.literal("tempmute").requires(src -> src.getSender().hasPermission("advancedbans.mute"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("duration", StringArgumentType.word()).suggests(durationSuggestions)
                                        .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                                .executes(ctx -> tempmute(ctx))))))
                .then(Commands.literal("unban").requires(src -> src.getSender().hasPermission("advancedbans.unban"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("reason", StringArgumentType.greedyString())
                                        .executes(ctx -> unban(ctx, true))))
                        .executes(ctx -> unban(ctx, false)))
                .then(Commands.literal("unmute").requires(src -> src.getSender().hasPermission("advancedbans.unmute"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("reason", StringArgumentType.greedyString())
                                        .executes(ctx -> unmute(ctx, true))))
                        .executes(ctx -> unmute(ctx, false)))
                .then(Commands.literal("kick").requires(src -> src.getSender().hasPermission("advancedbans.kick"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                        .executes(ctx -> kick(ctx)))))
                .then(Commands.literal("warn").requires(src -> src.getSender().hasPermission("advancedbans.warn"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("reason", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                        .executes(ctx -> warn(ctx)))))
                .then(Commands.literal("check").requires(src -> src.getSender().hasPermission("advancedbans.check"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .executes(ctx -> check(ctx))))
                .then(Commands.literal("history").requires(src -> src.getSender().hasPermission("advancedbans.history"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> history(ctx, IntegerArgumentType.getInteger(ctx, "page"))))
                                .executes(ctx -> history(ctx, 1))))
                .then(Commands.literal("alts").requires(src -> src.getSender().hasPermission("advancedbans.alts"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .executes(ctx -> alts(ctx))))
                .then(Commands.literal("banlist").requires(src -> src.getSender().hasPermission("advancedbans.banlist"))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> banlist(ctx, IntegerArgumentType.getInteger(ctx, "page"))))
                        .executes(ctx -> banlist(ctx, 1)))
                .then(Commands.literal("mutelist").requires(src -> src.getSender().hasPermission("advancedbans.banlist"))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> mutelist(ctx, IntegerArgumentType.getInteger(ctx, "page"))))
                        .executes(ctx -> mutelist(ctx, 1)))
                .then(Commands.literal("note").requires(src -> src.getSender().hasPermission("advancedbans.note"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("text", StringArgumentType.greedyString()).suggests(reasonSuggestions)
                                        .executes(ctx -> note(ctx)))))
                .then(Commands.literal("staffhistory").requires(src -> src.getSender().hasPermission("advancedbans.staffhistory"))
                        .then(Commands.argument("staff", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> staffHistory(ctx, IntegerArgumentType.getInteger(ctx, "page"))))
                                .executes(ctx -> staffHistory(ctx, 1))))
                .then(Commands.literal("staffstats").requires(src -> src.getSender().hasPermission("advancedbans.staffstats"))
                        .then(Commands.argument("staff", StringArgumentType.word()).suggests(userSuggestions)
                                .then(Commands.argument("days", IntegerArgumentType.integer(1, 365))
                                        .executes(ctx -> staffStats(ctx, IntegerArgumentType.getInteger(ctx, "days"))))
                                .executes(ctx -> staffStats(ctx, 30))))
                .then(Commands.literal("use").requires(src -> src.getSender().hasPermission("advancedbans.use"))
                        .then(Commands.argument("template", StringArgumentType.word()).suggests(templateSuggestions)
                                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                        .executes(ctx -> useTemplate(ctx, ""))
                                        .then(Commands.argument("options", StringArgumentType.greedyString())
                                                .executes(ctx -> useTemplate(ctx, StringArgumentType.getString(ctx, "options")))))))
                .then(Commands.literal("templates").requires(src -> src.getSender().hasPermission("advancedbans.templates"))
                        .executes(ctx -> listTemplates(ctx)))
                .then(Commands.literal("freeze").requires(src -> src.getSender().hasPermission("advancedbans.freeze"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .executes(ctx -> freeze(ctx))))
                .then(Commands.literal("ipexempt").requires(src -> src.getSender().hasPermission("advancedbans.ipexempt"))
                        .then(Commands.literal("add")
                                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                        .executes(ctx -> ipExempt(ctx, true))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                        .executes(ctx -> ipExempt(ctx, false))))
                        .then(Commands.literal("list").executes(ctx -> ipExemptList(ctx))))
                .then(Commands.literal("tp").requires(src -> src.getSender().hasPermission("advancedbans.tp"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .executes(ctx -> tp(ctx))))
                .then(Commands.literal("tphere").requires(src -> src.getSender().hasPermission("advancedbans.tp"))
                        .then(Commands.argument("user", StringArgumentType.word()).suggests(userSuggestions)
                                .executes(ctx -> tphere(ctx))))
                .then(Commands.literal("tpback").requires(src -> src.getSender().hasPermission("advancedbans.tp"))
                        .executes(ctx -> tpback(ctx)))
                .then(Commands.literal("preview").requires(src -> src.getSender().hasPermission("advancedbans.preview"))
                        .then(Commands.argument("screen", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    List.of("tempban", "permban", "ip-linked", "mute-chat", "mute-command", "mute-join")
                                            .forEach(builder::suggest);
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> preview(ctx))))
                .then(Commands.literal("reload").requires(src -> src.getSender().hasPermission("advancedbans.reload"))
                        .executes(ctx -> reload(ctx)))
                .then(Commands.literal("support")
                        .executes(ctx -> support(ctx)))
                .build();
    }

    private int help(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        sender.sendMessage(lang.get("prefix"));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/ab tempban|permban|tempmute|unban|unmute|kick|warn <user> [duration] [reason]")));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/ab check|history|alts|note <user>  |  /ab banlist|mutelist [page]")));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/ab staffhistory <staff> [page]  |  /ab staffstats <staff> [days]  |  /ab freeze <user>")));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/ab use <template> <user> [-s]  |  /ab templates  |  /ab ipexempt <add|remove|list>")));
        sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage",
                "/ab tp|tphere <user>  |  /ab tpback  |  /ab preview <screen>  |  /ab support  |  /ab reload")));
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

    /**
     * Shared ban flow for /ab tempban, /ab permban and /ab use (tempban/permban templates).
     * Handles last-IP lookup, the private-IP guard, the PunishIssueEvent veto, cache update,
     * kicking online matches and all notifications.
     */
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
                    Bukkit.getScheduler().runTask(plugin, () ->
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
                // WARN action is not valid inside an escalation ladder; the parser guarantees this.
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            Bukkit.getScheduler().runTask(plugin, () -> {
                boolean canSee = sender.hasPermission("advancedbans.view.ip");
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "/ab tp requires a player")));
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
            Bukkit.getScheduler().runTask(plugin, () -> staff.sendMessage(lang.get("teleported",
                    Placeholder.unparsed("staff", staff.getName()),
                    Placeholder.unparsed("target", target.getName()))));
        });
        return Command.SINGLE_SUCCESS;
    }

    private int tphere(CommandContext<CommandSourceStack> ctx) {
        String user = StringArgumentType.getString(ctx, "user");
        CommandSender sender = ctx.getSource().getSender();
        if (!(sender instanceof Player staff)) {
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "/ab tphere requires a player")));
            return Command.SINGLE_SUCCESS;
        }
        Player target = Bukkit.getPlayerExact(user);
        if (target == null) {
            sender.sendMessage(lang.get("unknown-player", Placeholder.unparsed("player", user)));
            return Command.SINGLE_SUCCESS;
        }
        if (target.hasPermission("advancedbans.exempt.tp")) {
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
            Bukkit.getScheduler().runTask(plugin, () -> {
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
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "/ab tpback requires a player")));
            return Command.SINGLE_SUCCESS;
        }
        Optional<Location> prev = teleports.previous(staff.getUniqueId());
        if (prev.isEmpty()) {
            sender.sendMessage(lang.get("no-teleport-back"));
            return Command.SINGLE_SUCCESS;
        }
        staff.teleportAsync(prev.get()).thenAccept(ok -> {
            if (ok) {
                Bukkit.getScheduler().runTask(plugin, () -> staff.sendMessage(lang.get("tpback-done")));
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    private int preview(CommandContext<CommandSourceStack> ctx) {
        String screen = StringArgumentType.getString(ctx, "screen");
        List<String> valid = List.of("tempban", "permban", "ip-linked", "mute-chat", "mute-command", "mute-join");
        CommandSender sender = ctx.getSource().getSender();
        if (!valid.contains(screen)) {
            sender.sendMessage(lang.get("usage", Placeholder.unparsed("usage", "/ab preview <" + String.join("|", valid) + ">")));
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
        if (online != null && online.hasPermission("advancedbans.exempt")) {
            sender.sendMessage(lang.get("target-exempt", Placeholder.unparsed("player", target.name())));
            return false;
        }
        return true;
    }

    private boolean isExemptIp(KnownPlayer target) {
        Player online = Bukkit.getPlayer(target.uuid());
        return online != null && online.hasPermission("advancedbans.exempt.ip")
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
            if (!online.hasPermission("advancedbans.notify")) {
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
}

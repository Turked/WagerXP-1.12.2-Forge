package com.mechgaming.wagerxp;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.minecraft.command.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;

final class BracketCommand extends CommandBase {
    public String getName() { return "wagerXP"; }
    public List<String> getAliases() { return Collections.singletonList("wagerxp"); }
    public String getUsage(ICommandSender sender) { return "/wagerXP bracket create | view [name] | dummy | claim <name> or /wagerXP payout"; }
    // 1.12 rejects even level-zero commands from non-operators by default.
    @Override
    public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return sender instanceof EntityPlayerMP;
    }

    static boolean admin(ICommandSender sender) {
        return sender.canUseCommand(2, "wagerXP");
    }

    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        if (args.length == 1 && args[0].equalsIgnoreCase("payout")) {
            if (!admin(sender)) throw new CommandException("commands.generic.permission");
            WagerXP.tables.toggleTest(player);
            return;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("bracket")) {
            if (args[1].equalsIgnoreCase("dummy") && args.length == 2) {
                if (!admin(sender)) throw new CommandException("commands.generic.permission");
                Brackets.INSTANCE.addDummy(player);
                return;
            }
            if (args[1].equalsIgnoreCase("create") && args.length == 2) {
                Brackets.INSTANCE.open(player, null);
                return;
            }
            if (args[1].equalsIgnoreCase("claim") && args.length > 2) {
                if (!admin(sender)) throw new CommandException("commands.generic.permission");
                Brackets.INSTANCE.claim(player, Brackets.INSTANCE.find(String.join(" ", Arrays.copyOfRange(args, 2, args.length))));
                return;
            }
            if (args[1].equalsIgnoreCase("view")) {
                Tournament t = Brackets.INSTANCE.find(String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
                if (t == null) throw new CommandException("Tournament not found.");
                Brackets.INSTANCE.open(player, t);
                return;
            }
        }
        throw new WrongUsageException(getUsage(sender));
    }

    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, BlockPos pos) {
        if (args.length == 1) return getListOfStringsMatchingLastWord(args, admin(sender) ? Arrays.asList("bracket", "payout") : Collections.singletonList("bracket"));
        if (args.length == 2) return getListOfStringsMatchingLastWord(args, admin(sender)
                ? Arrays.asList("create", "dummy", "view", "claim") : Arrays.asList("create", "view"));
        return Collections.emptyList();
    }
}

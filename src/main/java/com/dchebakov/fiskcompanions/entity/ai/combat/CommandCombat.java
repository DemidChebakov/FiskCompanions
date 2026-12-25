package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.ChatComponentText;

/** {@code /fccombat debug <on|off>}: writes what fighting characters see to the server log (ops only). */
public class CommandCombat extends CommandBase {

    @Override
    public String getCommandName() {
        return "fccombat";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/fccombat debug <on|off>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 2 || !"debug".equals(args[0]) || !"on".equals(args[1]) && !"off".equals(args[1])) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        CombatDebug.enabled = "on".equals(args[1]);
        sender.addChatMessage(
            new ChatComponentText(
                CombatDebug.enabled ? "Combat debug is on: see [combat] lines in the log" : "Combat debug is off"));
    }

    @Override
    @SuppressWarnings("rawtypes")
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        return args.length == 1 ? getListOfStringsMatchingLastWord(args, "debug")
            : args.length == 2 ? getListOfStringsMatchingLastWord(args, "on", "off") : null;
    }
}

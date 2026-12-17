package com.mechgaming.wagerxp;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.common.network.simpleimpl.*;

public final class BracketPacket implements IMessage {
    public static final int PUBLISH = 0, BET = 1, BEGIN = 2, WIN = 3, VOID = 4, CANCEL_ALL = 5, CLOSE = 6, PULL = 7;
    long token;
    int action, match, side, xp;
    String name;
    List<String> players;

    public static void send(long token, int action, int match, int side, int xp, String name, List<String> players) {
        BracketPacket packet = new BracketPacket();
        packet.token = token;
        packet.action = action;
        packet.match = match;
        packet.side = side;
        packet.xp = xp;
        packet.name = name;
        packet.players = players;
        WagerNetwork.CHANNEL.sendToServer(packet);
    }

    public void toBytes(ByteBuf buffer) {
        PacketBuffer out = new PacketBuffer(buffer);
        out.writeLong(token).writeByte(action).writeInt(match).writeByte(side).writeInt(xp);
        if (action == PUBLISH) {
            out.writeString(name);
            out.writeByte(players.size());
            for (String player : players) out.writeString(player);
        }
    }

    public void fromBytes(ByteBuf buffer) {
        PacketBuffer in = new PacketBuffer(buffer);
        token = in.readLong();
        action = in.readUnsignedByte();
        match = in.readInt();
        side = in.readUnsignedByte();
        xp = in.readInt();
        if (action == PUBLISH) {
            name = in.readString(40);
            players = new ArrayList<>();
            int count = in.readUnsignedByte();
            if (count > Tournament.LIMIT) return;
            for (int i = 0; i < count; i++) players.add(in.readString(16));
        }
    }

    public static final class Handler implements IMessageHandler<BracketPacket, IMessage> {
        public IMessage onMessage(BracketPacket packet, MessageContext context) {
            EntityPlayerMP sender = context.getServerHandler().player;
            sender.getServerWorld().addScheduledTask(() -> Brackets.INSTANCE.act(sender, packet));
            return null;
        }
    }
}

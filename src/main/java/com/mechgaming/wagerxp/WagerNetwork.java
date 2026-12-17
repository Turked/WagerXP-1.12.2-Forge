package com.mechgaming.wagerxp;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

public final class WagerNetwork {
    public static final int START = 0;
    public static final int SELECT = 1;
    public static final int PLACE = 2;
    public static final int END_TURN = 3;
    public static final int PAYLINE = 4;
    public static final int SPIN = 5;
    public static final int HIT = 6;
    public static final int STAND = 7;
    public static final int SPLIT = 8;
    public static final int DOUBLE = 9;
    public static final int REPLAY = 10;

    static final int OK = 0;
    static final int INVALID = 1;
    static final int NO_XP = 2;
    static final int BUSY = 3;
    static final int OTHER_TABLE = 4;
    static final int SAVE_FAILED = 5;

    static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(WagerXP.ID);

    private WagerNetwork() {
    }

    static void panel(EntityPlayerMP player, NBTTagCompound tag) {
        Panel panel = new Panel();
        panel.data = tag;
        CHANNEL.sendTo(panel, player);
    }

    public static final class Panel implements IMessage {
        private NBTTagCompound data;
        public void toBytes(ByteBuf buffer) { ByteBufUtils.writeTag(buffer, data); }
        public void fromBytes(ByteBuf buffer) { data = ByteBufUtils.readTag(buffer); }
    }

    public static final class PanelHandler implements IMessageHandler<Panel, IMessage> {
        public IMessage onMessage(Panel panel, MessageContext context) {
            WagerXP.proxy.panel(panel.data);
            return null;
        }
    }

    static void register() {
        CHANNEL.registerMessage(PanelHandler.class, Panel.class, 2, Side.CLIENT);
        CHANNEL.registerMessage(BracketPacket.Handler.class, BracketPacket.class, 3, Side.SERVER);
        CHANNEL.registerMessage(RequestHandler.class, Request.class, 0, Side.SERVER);
        CHANNEL.registerMessage(StateHandler.class, State.class, 1, Side.CLIENT);
    }

    public static void send(State state, long sequence, int action, int value) {
        Request request = new Request();
        request.window = state.window;
        request.token = state.token;
        request.sequence = sequence;
        request.action = action;
        request.value = value;
        CHANNEL.sendToServer(request);
    }

    public static final class Request implements IMessage {
        private int window;
        private long token;
        private long sequence;
        private int action;
        private int value;

        @Override
        public void toBytes(ByteBuf buffer) {
            buffer.writeByte(window);
            buffer.writeLong(token);
            buffer.writeLong(sequence);
            buffer.writeByte(action);
            buffer.writeInt(value);
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            window = buffer.readUnsignedByte();
            token = buffer.readLong();
            sequence = buffer.readLong();
            action = buffer.readUnsignedByte();
            value = buffer.readInt();
        }
    }

    public static final class RequestHandler implements IMessageHandler<Request, IMessage> {
        @Override
        public IMessage onMessage(Request request, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                if (!(player.openContainer instanceof WagerMenu) || !player.connection.netManager.isChannelOpen()) {
                    return;
                }
                WagerMenu menu = (WagerMenu) player.openContainer;
                if (menu.acceptRequest(player, request.window, request.token, request.sequence)) {
                    WagerXP.tables.act(menu, request.action, request.value);
                }
            });
            return null;
        }
    }

    public static final class State implements IMessage {
        public int window;
        public long token;
        public int xp;
        public int seat;
        public boolean canStart;
        public boolean canHold;
        public long spent;
        public int stake;
        public long net;
        public boolean settled;
        public int error;
        public NBTTagCompound board;

        @Override
        public void toBytes(ByteBuf buffer) {
            buffer.writeByte(window);
            buffer.writeLong(token);
            buffer.writeInt(xp);
            buffer.writeByte(seat);
            buffer.writeBoolean(canStart);
            buffer.writeBoolean(canHold);
            buffer.writeLong(spent);
            buffer.writeInt(stake);
            buffer.writeLong(net);
            buffer.writeBoolean(settled);
            buffer.writeByte(error);
            ByteBufUtils.writeTag(buffer, board);
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            window = buffer.readUnsignedByte();
            token = buffer.readLong();
            xp = buffer.readInt();
            seat = buffer.readByte();
            canStart = buffer.readBoolean();
            canHold = buffer.readBoolean();
            spent = buffer.readLong();
            stake = buffer.readInt();
            net = buffer.readLong();
            settled = buffer.readBoolean();
            error = buffer.readUnsignedByte();
            board = ByteBufUtils.readTag(buffer);
        }
    }

    public static final class StateHandler implements IMessageHandler<State, IMessage> {
        @Override
        public IMessage onMessage(State state, MessageContext context) {
            WagerXP.proxy.receiveState(state);
            return null;
        }
    }
}

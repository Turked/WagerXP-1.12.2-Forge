package com.mechgaming.wagerxp;

import java.io.File;
import java.util.EnumSet;
import java.util.Locale;
import mod.casinocraft.CasinoKeeper;
import mod.casinocraft.blocks.BlockCardTableBase;
import mod.casinocraft.blocks.BlockCardTableWide;
import mod.casinocraft.blocks.BlockSlotMachine;
import mod.casinocraft.logic.LogicBase;
import mod.casinocraft.logic.other.LogicSlotGame;
import mod.casinocraft.tileentities.TileEntityBoard;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.config.Configuration;

public enum Game {
    ROULETTE("roulette", 0),
    SLOTS("slots", 1),
    BLACKJACK("blackjack", 2);

    public final String configName;
    public final int guiId;

    Game(String configName, int guiId) {
        this.configName = configName;
        this.guiId = guiId;
    }

    static EnumSet<Game> loadWhitelist(File file) {
        Configuration config = new Configuration(file);
        config.load();
        String[] names = config.getStringList("enabledGames", "server", new String[]{"roulette", "slots", "blackjack"},
                "Games that use raw XP. Valid entries: roulette, slots, blackjack. Restart after editing.");
        GamePolicy.restrict = config.getBoolean("disableUnsupportedGames", "server", true,
                "Disable games outside enabledGames, including their recipes and inventory entries.");
        EnumSet<Game> games = EnumSet.noneOf(Game.class);
        for (String name : names) {
            String value = name.trim().toLowerCase(Locale.ROOT);
            switch (value) {
                case "roulette": games.add(ROULETTE); break;
                case "slots": games.add(SLOTS); break;
                case "blackjack": games.add(BLACKJACK); break;
                default: WagerXP.log.warn("Unknown enabled game: {}", name);
            }
        }
        if (config.hasChanged()) {
            config.save();
        }
        return games;
    }

    static Game forBoard(TileEntityBoard board) {
        if (board.tableID == 3) {
            return SLOTS;
        }
        if (board.tableID == 1 || board.tableID == 2) {
            if (board.getModule() == CasinoKeeper.MODULE_MINO_RED) {
                return ROULETTE;
            }
            if (board.getModule() == CasinoKeeper.MODULE_CARD_BLACK) {
                return BLACKJACK;
            }
        }
        return null;
    }

    public LogicBase createLogic(int tableId) {
        switch (this) {
            case ROULETTE: return new RouletteLogic(tableId);
            case SLOTS: return new LogicSlotGame(tableId);
            case BLACKJACK: return new BlackjackLogic(tableId);
            default: throw new AssertionError(this);
        }
    }

    static TileEntityBoard boardAt(World world, BlockPos pos) {
        if (!world.isBlockLoaded(pos)) {
            return null;
        }
        TileEntity tile = world.getTileEntity(pos);
        return tile instanceof TileEntityBoard ? (TileEntityBoard) tile : null;
    }

    static TileEntityBoard clickedBoard(World world, BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof BlockSlotMachine) {
            return boardAt(world, state.getValue(BlockSlotMachine.PRIMARY) ? pos : pos.down());
        }
        if (block instanceof BlockCardTableWide) {
            EnumFacing facing = state.getValue(BlockCardTableWide.FACING);
            return boardAt(world, state.getValue(BlockCardTableWide.PRIMARY) ? pos : pos.offset(facing.rotateY()));
        }
        return block instanceof BlockCardTableBase ? boardAt(world, pos) : null;
    }
}

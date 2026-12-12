package com.github.tartaricacid.touhoulittlemaid.compat.expandedstorage;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.api.bauble.IChestType;
import com.github.tartaricacid.touhoulittlemaid.inventory.chest.ChestManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;

public final class ExpandedChestType implements IChestType {
    private static final String PACKAGE = "compasses.expandedstorage.impl.block.";
    private final Class<?> chestClass;
    private final Property<?> chestType;
    private final Method getDirection;
    private final Method isBlocked;
    private final Method canUse;
    private final Method getLockable;
    private final Method writeLock;

    public static void register(ChestManager manager) {
        if (ModList.get().isLoaded("expandedstorage")) {
            try {
                manager.add(new ExpandedChestType());
            } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
                TouhouLittleMaid.LOGGER.warn("Failed to register Expanded Storage chest support", e);
            }
        }
    }

    // 避免依赖不可用的 Maven 构件，注册时一次性解析 Expanded Storage 10.2.2 的接口。
    private ExpandedChestType() throws ReflectiveOperationException {
        chestClass = Class.forName(PACKAGE + "entity.OldChestBlockEntity");
        Class<?> block = Class.forName(PACKAGE + "AbstractChestBlock");
        chestType = (Property<?>) block.getField("CURSED_CHEST_TYPE").get(null);
        getDirection = block.getMethod("getDirectionToAttached", BlockState.class);
        isBlocked = block.getMethod("isAccessBlocked", LevelAccessor.class, BlockPos.class);
        canUse = chestClass.getMethod("canBeUsedBy", ServerPlayer.class);
        getLockable = chestClass.getMethod("getLockable");
        writeLock = getLockable.getReturnType().getMethod("writeLock", CompoundTag.class);
    }

    @Override
    public boolean isChest(BlockEntity chest) {
        return chestClass.isInstance(chest);
    }

    @Override
    public boolean canOpenByPlayer(BlockEntity chest, Player player) {
        return player instanceof ServerPlayer serverPlayer && canAccess(chest, serverPlayer);
    }

    @Override
    public int getOpenCount(BlockGetter level, BlockPos pos, BlockEntity chest) {
        return canAccess(chest, null) ? ALLOW_COUNT : DENY_COUNT;
    }

    private boolean canAccess(BlockEntity chest, @Nullable ServerPlayer player) {
        if (!isChest(chest)) {
            return false;
        }
        Level level = chest.getLevel();
        if (level == null) {
            return false;
        }
        try {
            if (!canAccessHalf(level, chest, player)) {
                return false;
            }
            BlockState state = chest.getBlockState();
            if (isSingle(state)) {
                return true;
            }
            // 双联箱的物品接口包含两侧，不能只检查绑定的一侧，也不能强制加载区块。
            Direction direction = (Direction) getDirection.invoke(null, state);
            BlockPos otherPos = chest.getBlockPos().relative(direction);
            if (!level.hasChunkAt(otherPos)) {
                return false;
            }
            BlockEntity other = level.getBlockEntity(otherPos);
            return isChest(other) && other.getBlockState().is(state.getBlock())
                    && !isSingle(other.getBlockState())
                    && getDirection.invoke(null, other.getBlockState()) == direction.getOpposite()
                    && canAccessHalf(level, other, player);
        } catch (ReflectiveOperationException | IllegalArgumentException | ClassCastException e) {
            TouhouLittleMaid.LOGGER.warn("Failed to check Expanded Storage chest at {}", chest.getBlockPos(), e);
            return false;
        }
    }

    private boolean isSingle(BlockState state) {
        return state.getValue(chestType) instanceof Enum<?> type && type.name().equals("SINGLE");
    }

    private boolean canAccessHalf(Level level, BlockEntity chest, @Nullable ServerPlayer player) throws ReflectiveOperationException {
        if (chest.isRemoved() || !chest.getBlockState().hasProperty(chestType)
                || (boolean) isBlocked.invoke(chest.getBlockState().getBlock(), level, chest.getBlockPos())) {
            return false;
        }
        if (player != null) {
            return (boolean) canUse.invoke(chest, player);
        }
        // 自动传输没有持钥匙的玩家，绑定后再上锁也应停止传输。
        CompoundTag lock = new CompoundTag();
        writeLock.invoke(getLockable.invoke(chest), lock);
        return lock.isEmpty();
    }
}

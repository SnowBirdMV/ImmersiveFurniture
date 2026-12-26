import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.pixelrus.testplayers.*;

/** Furniture is not stored and sent twice, and nothing of it gets lost by that. The first two fail with the original 0.4.1. */
class FurnitureCopyTests {
    private static final String ID = "immersive_furniture:furniture";

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ItemStack furniture(CompoundTag design) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(ID)));
        var type = (DataComponentType) BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse(ID));
        stack.set(type, type.codec().parse(NbtOps.INSTANCE, design).getOrThrow());
        return stack;
    }

    private static CompoundTag design() throws Exception {
        return TagParser.parseTag("{Name:\"playtest " + System.nanoTime() + "\",Author:\"playtest\",SizeX:1,SizeY:1,SizeZ:1,Elements:[{Type:\"element\"}]}");
    }

    private static boolean hasCopy(CompoundTag block) {
        return block.getCompound("components").contains(ID);
    }

    /** Places it as a player does and returns where it stands. */
    private static BlockPos place(T t, TestPlayer a, CompoundTag design) {
        t.at(a, 5, 5);
        BlockPos floor = t.plot.offset(5, -1, 7);
        t.on(() -> {
            a.entity().setItemInHand(InteractionHand.MAIN_HAND, furniture(design));
            return null;
        });
        a.useOn(floor, Direction.UP);
        t.eventually("the furniture stands", () -> t.level().getBlockEntity(floor.above()) != null);
        return floor.above();
    }

    @PlayTest(value = "placed furniture keeps its design once, not twice, and drops it when broken", needs = "immersive_furniture", seconds = 60)
    static void placeAndBreak(T t) throws Exception {
        var a = t.player();
        CompoundTag design = design();
        BlockPos pos = place(t, a, design);
        CompoundTag saved = t.on(() -> t.level().getBlockEntity(pos).saveWithoutMetadata(t.server.registryAccess()));
        t.check("the design is in the block", saved.getString("FurnitureHash").length() == 64, saved);
        t.check("there is no second copy", !hasCopy(saved), saved);

        String name = design.getString("Name");
        a.mine(pos);
        t.eventually("it is broken", () -> t.block(pos).isAir());
        t.eventually("the player gets the same furniture back", () -> a.entity().getInventory().items.stream().anyMatch(s -> s.getHoverName().getString().equals(name))
                || t.level().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4)).stream().anyMatch(e -> e.getItem().getHoverName().getString().equals(name)));
    }

    @PlayTest(value = "furniture from before the fix is sent without its second copy, and the save file keeps it", needs = "immersive_furniture", seconds = 60)
    static void oldFurniture(T t) throws Exception {
        var a = t.player();
        CompoundTag design = design();
        BlockPos pos = place(t, a, design);
        t.on(() -> {
            var registries = t.server.registryAccess();
            BlockEntity block = t.level().getBlockEntity(pos);
            CompoundTag old = block.saveWithoutMetadata(registries);
            CompoundTag copy = new CompoundTag();
            copy.put(ID, design);
            old.put("components", copy);
            block.loadWithComponents(old, registries);
            CompoundTag saved = block.saveWithoutMetadata(registries), sent = block.getUpdateTag(registries);
            t.check("the save file still has the copy", hasCopy(saved), saved);
            t.check("players do not get the copy", !hasCopy(sent), sent);
            t.same("players get the design", saved.getString("FurnitureHash"), sent.getString("FurnitureHash"));
            return null;
        });
    }
}

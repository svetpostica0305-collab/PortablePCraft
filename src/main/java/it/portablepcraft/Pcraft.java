package it.portablepcraft;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.itemgroup.FabricItemGroupBuilder;
import net.fabricmc.fabric.api.command.v1.CommandRegistrationCallback;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.registry.Registry;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public class Pcraft implements ModInitializer {
    public static final String ID = "portablepcraft";
    public static Identifier id(String s) { return new Identifier(ID, s); }

    public static Item PC, LAPTOP, PHONE, USB, FOLDER, TXT;
    public static final ItemGroup GROUP = FabricItemGroupBuilder.build(id("tab"), () -> new ItemStack(PC));
    public static final DeviceBlock PC_BLOCK = new DeviceBlock("pc", Block.createCuboidShape(1, 0, 1, 15, 15, 15));
    public static final DeviceBlock LAPTOP_BLOCK = new DeviceBlock("laptop", Block.createCuboidShape(2, 0, 2, 14, 10, 14));
    public static BlockEntityType<DeviceEntity> DEVICE_ENTITY;

    private static Item.Settings one() { return new Item.Settings().group(GROUP).maxCount(1); }
    private static Item item(String n, Item i) { return Registry.register(Registry.ITEM, id(n), i); }

    @Override public void onInitialize() {
        Registry.register(Registry.BLOCK, id("pc"), PC_BLOCK);
        Registry.register(Registry.BLOCK, id("laptop"), LAPTOP_BLOCK);
        PC = item("pc", new BlockItem(PC_BLOCK, one()));
        LAPTOP = item("laptop", new LaptopItem(LAPTOP_BLOCK, one()));
        PHONE = item("phone", new PhoneItem(one()));
        USB = item("usb", new Item(one()));
        FOLDER = item("folder", new NodeItem(one()));
        TXT = item("txt", new NodeItem(one()));
        DEVICE_ENTITY = Registry.register(Registry.BLOCK_ENTITY_TYPE, id("device"),
            BlockEntityType.Builder.create(DeviceEntity::new, PC_BLOCK, LAPTOP_BLOCK).build(null));
        Net.register();
        commands();
    }

    /** ID del disco di un oggetto, creato al primo uso. */
    public static int diskOf(ServerPlayerEntity p, ItemStack s, String type) {
        CompoundTag t = s.getOrCreateTag();
        Fs fs = Fs.get(p.getServer());
        if (fs.disk(t.getInt("disk")) == null) t.putInt("disk", fs.create(type, p.getUuid()));
        return t.getInt("disk");
    }

    public static class LaptopItem extends BlockItem {
        LaptopItem(Block b, Item.Settings s) { super(b, s); }
        @Override public ActionResult useOnBlock(ItemUsageContext c) {
            // Maiusc + clic destro = appoggia; clic destro = apri
            PlayerEntity p = c.getPlayer();
            return p != null && p.isSneaking() ? super.useOnBlock(c) : ActionResult.PASS;
        }
        @Override public TypedActionResult<ItemStack> use(World w, PlayerEntity p, Hand h) {
            ItemStack s = p.getStackInHand(h);
            if (!w.isClient) Net.open((ServerPlayerEntity) p, diskOf((ServerPlayerEntity) p, s, "laptop"), null);
            return TypedActionResult.success(s);
        }
    }
    public static class PhoneItem extends Item {
        PhoneItem(Item.Settings s) { super(s); }
        @Override public TypedActionResult<ItemStack> use(World w, PlayerEntity p, Hand h) {
            ItemStack s = p.getStackInHand(h);
            if (!w.isClient) Net.open((ServerPlayerEntity) p, diskOf((ServerPlayerEntity) p, s, "phone"), null);
            return TypedActionResult.success(s);
        }
    }
    /** Cartella e file .txt fisici: mostrano il nome del contenuto. */
    public static class NodeItem extends Item {
        NodeItem(Item.Settings s) { super(s); }
        @Override public net.minecraft.text.Text getName(ItemStack s) {
            if (s.hasTag() && s.getTag().contains("node"))
                return new net.minecraft.text.LiteralText(s.getTag().getCompound("node").getString("name"));
            return super.getName(s);
        }
    }

    public static class DeviceEntity extends BlockEntity {
        public int disk;
        public DeviceEntity() { super(DEVICE_ENTITY); }
        @Override public void fromTag(BlockState s, CompoundTag t) { super.fromTag(s, t); disk = t.getInt("disk"); }
        @Override public CompoundTag toTag(CompoundTag t) { super.toTag(t); t.putInt("disk", disk); return t; }
    }

    public static class DeviceBlock extends HorizontalFacingBlock implements BlockEntityProvider {
        private final String type;
        private final VoxelShape shape;
        DeviceBlock(String type, VoxelShape shape) {
            super(AbstractBlock.Settings.of(Material.METAL).strength(1.0f).nonOpaque());
            this.type = type;
            this.shape = shape;
            setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH));
        }
        @Override protected void appendProperties(StateManager.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getPlacementState(ItemPlacementContext c) {
            return getDefaultState().with(FACING, c.getPlayerFacing().getOpposite());
        }
        @Override public VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) { return shape; }
        @Override public BlockEntity createBlockEntity(BlockView w) { return new DeviceEntity(); }
        @Override public void onPlaced(World w, BlockPos pos, BlockState s, LivingEntity e, ItemStack stack) {
            BlockEntity be = w.getBlockEntity(pos);
            if (be instanceof DeviceEntity && stack.hasTag()) { ((DeviceEntity) be).disk = stack.getTag().getInt("disk"); be.markDirty(); }
        }
        @Override public ActionResult onUse(BlockState s, World w, BlockPos pos, PlayerEntity p, Hand h, BlockHitResult hit) {
            BlockEntity be = w.getBlockEntity(pos);
            if (!w.isClient && be instanceof DeviceEntity) {
                DeviceEntity d = (DeviceEntity) be;
                Fs fs = Fs.get(((ServerPlayerEntity) p).getServer());
                if (fs.disk(d.disk) == null) { d.disk = fs.create(type, p.getUuid()); d.markDirty(); }
                Net.open((ServerPlayerEntity) p, d.disk, pos);
            }
            return ActionResult.success(w.isClient);
        }
        @Override public void onStateReplaced(BlockState s, World w, BlockPos pos, BlockState ns, boolean moved) {
            if (s.getBlock() != ns.getBlock()) {
                BlockEntity be = w.getBlockEntity(pos);
                if (!w.isClient && be instanceof DeviceEntity) {
                    ItemStack drop = new ItemStack(this);
                    if (((DeviceEntity) be).disk > 0) drop.getOrCreateTag().putInt("disk", ((DeviceEntity) be).disk);
                    ItemScatterer.spawn(w, pos.getX(), pos.getY(), pos.getZ(), drop);
                }
                super.onStateReplaced(s, w, pos, ns, moved);
            }
        }
    }

    // ---- comandi /pcraft (solo operatori) ----
    private static void commands() {
        CommandRegistrationCallback.EVENT.register((disp, dedicated) -> disp.register(
            CommandManager.literal("pcraft").requires(s -> s.hasPermissionLevel(2))
            .then(CommandManager.literal("dai").then(CommandManager.argument("oggetto", StringArgumentType.word())
                .suggests((c, b) -> { for (String n : new String[]{"pc", "laptop", "phone", "usb", "folder", "txt"}) b.suggest(n); return b.buildFuture(); })
                .executes(c -> give(c.getSource(), StringArgumentType.getString(c, "oggetto")))))
            .then(CommandManager.literal("cartella").then(CommandManager.argument("nome", StringArgumentType.greedyString())
                .executes(c -> run(c.getSource(), "mkdir", StringArgumentType.getString(c, "nome")))))
            .then(CommandManager.literal("formatta").executes(c -> run(c.getSource(), "format", "")))
            .then(CommandManager.literal("lettera").then(CommandManager.argument("lettera", StringArgumentType.word())
                .executes(c -> run(c.getSource(), "letter", StringArgumentType.getString(c, "lettera")))))));
    }
    private static int give(ServerCommandSource src, String n) throws CommandSyntaxException {
        Item i = Registry.ITEM.get(id(n));
        if (i == Items.AIR) { src.sendError(new TranslatableText("msg.portablepcraft.unknown")); return 0; }
        src.getPlayer().giveItemStack(new ItemStack(i));
        return 1;
    }
    private static int run(ServerCommandSource src, String op, String arg) throws CommandSyntaxException {
        ServerPlayerEntity p = src.getPlayer();
        ItemStack s = p.getMainHandStack();
        String type = s.getItem() == USB ? "usb" : s.getItem() == PHONE ? "phone" : s.getItem() == LAPTOP ? "laptop" : null;
        if (type == null || (!op.equals("mkdir") && !type.equals("usb"))) {
            src.sendError(new TranslatableText("msg.portablepcraft.hold"));
            return 0;
        }
        CompoundTag d = Fs.get(p.getServer()).disk(diskOf(p, s, type));
        boolean ok = op.equals("mkdir") ? Net.make(d, "", arg, true, "") : op.equals("format") ? Net.format(d) : Net.letter(d, arg);
        Fs.get(p.getServer()).markDirty();
        src.sendFeedback(new TranslatableText(ok ? "msg.portablepcraft.ok" : "msg.portablepcraft.error"), false);
        return ok ? 1 : 0;
    }
}

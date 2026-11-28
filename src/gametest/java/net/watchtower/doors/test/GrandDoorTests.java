package net.watchtower.doors.test;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.watchtower.doors.GrandDoorBlock;

/**
 * Doors are put down cell by cell, closed, the way the city generator does it by setblock.
 * The test plot is 8x8x8; the floor is y 0 and doors stand on y 1.
 */
public class GrandDoorTests {
	private static final BlockPos ORIGIN = new BlockPos(3, 1, 3);

	// ---- helpers --------------------------------------------------------------------------

	private static GrandDoorBlock door(String name) {
		Block block = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("granddoors", name));
		if (block instanceof GrandDoorBlock door) {
			return door;
		}
		throw new IllegalStateException("not registered: " + name);
	}

	private static IntegerProperty row(GrandDoorBlock door) {
		return (IntegerProperty) door.getStateDefinition().getProperty("row");
	}

	/** A cell's state with its row set; a door one tall has no row. */
	private static BlockState inRow(GrandDoorBlock door, BlockState state, int row) {
		return door.rowProperty() == null ? state : state.setValue(row(door), row);
	}

	private static BlockPos closedCell(Direction facing, int part, int row) {
		return ORIGIN.relative(facing.getClockWise(), part).above(row);
	}

	/** Where a single door's cell is when open. */
	private static BlockPos openCell(Direction facing, DoorHingeSide hinge, int part, int row) {
		int at = hinge == DoorHingeSide.LEFT ? 0 : 2;
		return ORIGIN.relative(facing.getClockWise(), at).relative(facing, Math.abs(part - at)).above(row);
	}

	private static List<BlockPos> closedCells(GrandDoorBlock door, Direction facing) {
		List<BlockPos> all = new ArrayList<>();
		for (int part = 0; part < door.width(); part++) {
			for (int row = 0; row < door.height(); row++) {
				all.add(closedCell(facing, part, row));
			}
		}
		return all;
	}

	private static List<BlockPos> openCells(GrandDoorBlock door, Direction facing, DoorHingeSide hinge) {
		List<BlockPos> all = new ArrayList<>();
		for (int part = 0; part < 3; part++) {
			for (int row = 0; row < door.height(); row++) {
				all.add(openCell(facing, hinge, part, row));
			}
		}
		return all;
	}

	private static void floor(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static void build(GameTestHelper helper, GrandDoorBlock door, Direction facing, DoorHingeSide hinge) {
		build(helper, door, facing, hinge, false);
	}

	private static void build(GameTestHelper helper, GrandDoorBlock door, Direction facing, DoorHingeSide hinge, boolean front) {
		for (int part = 0; part < door.width(); part++) {
			for (int row = 0; row < door.height(); row++) {
				BlockState state = door.defaultBlockState().setValue(GrandDoorBlock.FACING, facing);
				if (!door.fence()) {
					state = state.setValue(GrandDoorBlock.FRONT, front);
				}
				state = inRow(door, state, row);
				if (door.partProperty() != null) {
					state = state.setValue(door.partProperty(), part);
				}
				if (!door.split()) {
					state = state.setValue(GrandDoorBlock.HINGE, hinge);
				}
				helper.setBlock(closedCell(facing, part, row), state);
			}
		}
	}

	private static void use(GameTestHelper helper, BlockPos pos) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		helper.useBlock(pos, player);
	}

	private static void mine(GameTestHelper helper, BlockPos pos, ItemStack tool) {
		if (helper.makeMockServerPlayer(GameType.SURVIVAL) instanceof ServerPlayer player) {
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, tool);
			player.gameMode.destroyBlock(helper.absolutePos(pos));
		} else {
			helper.fail(Component.literal("the mock server player is not a ServerPlayer"));
		}
	}

	private static void assertDoor(GameTestHelper helper, GrandDoorBlock door, List<BlockPos> cells, boolean open) {
		for (BlockPos cell : cells) {
			helper.assertBlockPresent(door, cell);
			helper.assertTrue(helper.getBlockState(cell).getValue(GrandDoorBlock.OPEN) == open,
				Component.literal("cell " + cell + " should have open=" + open));
		}
	}

	private static void assertGone(GameTestHelper helper, List<BlockPos> cells) {
		for (BlockPos cell : cells) {
			helper.assertBlockPresent(Blocks.AIR, cell);
		}
	}

	private static void assertDropped(GameTestHelper helper, GrandDoorBlock door, int expected) {
		AABB plot = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(10);
		int count = 0;
		for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, plot)) {
			if (item.getItem().is(door.asItem())) {
				count += item.getItem().getCount();
			}
		}
		int found = count;
		helper.assertTrue(found == expected, Component.literal("dropped " + found + " door items, expected " + expected));
	}

	// ---- split doors ----------------------------------------------------------------------

	private static void splitByHand(GameTestHelper helper, String name, Direction facing) {
		GrandDoorBlock door = door(name);
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		List<BlockPos> cells = closedCells(door, facing);
		helper.startSequence()
			.thenExecute(() -> assertDoor(helper, door, cells, false))
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, cells, true);
				BlockPos end = closedCell(facing, 0, 0);
				BlockState state = helper.getBlockState(end);
				AABB leaf = state.getCollisionShape(helper.getLevel(), helper.absolutePos(end)).bounds();
				double reach = Math.max(leaf.getXsize(), leaf.getZsize());
				double want = door.width() / 2.0;
				helper.assertTrue(Math.abs(reach - want) < 1e-6, Component.literal("open leaf should be " + want + " long, was " + reach));
				helper.assertTrue(state.hasLargeCollisionShape() == want > 1, Component.literal("open leaf collides past its cell only if longer than it"));
				for (int part = 1; part < door.width() - 1; part++) {
					BlockPos middle = closedCell(facing, part, 0);
					helper.assertTrue(helper.getBlockState(middle).getCollisionShape(helper.getLevel(), helper.absolutePos(middle)).isEmpty(),
						Component.literal("the middle of an open split door should be free"));
				}
			})
			.thenExecute(() -> use(helper, closedCell(facing, door.width() - 1, door.height() - 1)))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, door, cells, false))
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void splitOpensByHandNorth(GameTestHelper helper) {
		splitByHand(helper, "oak_split_door_3x2", Direction.NORTH);
	}

	@GameTest(maxTicks = 100)
	public void splitOpensByHandEast(GameTestHelper helper) {
		splitByHand(helper, "spruce_split_door_3x3", Direction.EAST);
	}

	@GameTest(maxTicks = 100)
	public void splitOpensByHandSouth(GameTestHelper helper) {
		splitByHand(helper, "dark_oak_split_door_3x4", Direction.SOUTH);
	}

	@GameTest(maxTicks = 100)
	public void splitOpensByHandWest(GameTestHelper helper) {
		splitByHand(helper, "oak_split_door_3x2", Direction.WEST);
	}

	@GameTest(maxTicks = 100)
	public void stoneOpensByHand(GameTestHelper helper) {
		splitByHand(helper, "stone_brick_split_door_3x3", Direction.NORTH);
	}

	@GameTest(maxTicks = 100)
	public void tallStoneOpensByHand(GameTestHelper helper) {
		splitByHand(helper, "cobblestone_split_door_3x4", Direction.WEST);
	}

	@GameTest(maxTicks = 100)
	public void doubleDoorOpensInPlace(GameTestHelper helper) {
		splitByHand(helper, "oak_split_door_2x2", Direction.NORTH);
	}

	@GameTest(maxTicks = 100)
	public void fourWideArchedOpens(GameTestHelper helper) {
		splitByHand(helper, "oak_arched_split_door_4x3", Direction.EAST);
	}

	@GameTest(maxTicks = 100)
	public void ironGateOpensByHand(GameTestHelper helper) {
		splitByHand(helper, "iron_arched_split_gate_3x3", Direction.SOUTH);
	}

	@GameTest(maxTicks = 100)
	public void ironDoorOpensByHand(GameTestHelper helper) {
		splitByHand(helper, "iron_split_door_4x4", Direction.WEST);
	}

	/** A single leaf one or two blocks long opens without its cells moving. */
	private static void singleInPlace(GameTestHelper helper, String name, Direction facing, DoorHingeSide hinge) {
		GrandDoorBlock door = door(name);
		floor(helper);
		build(helper, door, facing, hinge);
		List<BlockPos> cells = closedCells(door, facing);
		int hingePart = hinge == DoorHingeSide.LEFT ? 0 : door.width() - 1;
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 0, 0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, cells, true);
				for (int part = 0; part < door.width(); part++) {
					BlockPos cell = closedCell(facing, part, 1);
					var shape = helper.getBlockState(cell).getCollisionShape(helper.getLevel(), helper.absolutePos(cell));
					if (part == hingePart) {
						double reach = Math.max(shape.bounds().getXsize(), shape.bounds().getZsize());
						helper.assertTrue(Math.abs(reach - door.width()) < 1e-6,
							Component.literal("open leaf should be " + door.width() + " long, was " + reach));
					} else {
						helper.assertTrue(shape.isEmpty(), Component.literal("only the hinge column carries the open leaf"));
					}
				}
			})
			.thenExecute(() -> use(helper, closedCell(facing, hingePart, 1)))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, door, cells, false))
			.thenSucceed();
	}

	/** The door of one block: it opens, closes and drops one item. */
	private static void hatch(GameTestHelper helper, String name, Direction facing, boolean front) {
		GrandDoorBlock door = door(name);
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT, front);
		BlockPos closed = closedCell(facing, 0, 0);
		BlockPos open = front ? closed.relative(facing) : closed;
		helper.startSequence()
			.thenExecute(() -> use(helper, closed))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, door, List.of(open), true))
			.thenExecute(() -> use(helper, open))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, door, List.of(closed), false))
			.thenExecute(() -> mine(helper, closed, new ItemStack(Items.IRON_PICKAXE)))
			.thenIdle(2)
			.thenExecute(() -> {
				helper.assertBlockPresent(Blocks.AIR, closed);
				assertDropped(helper, door, 1);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void oneByOneOpens(GameTestHelper helper) {
		hatch(helper, "oak_door_1x1", Direction.NORTH, false);
	}

	@GameTest(maxTicks = 100)
	public void oneByOneOnTheFrontFaceOpens(GameTestHelper helper) {
		hatch(helper, "iron_gate_1x1", Direction.EAST, true);
	}

	@GameTest(maxTicks = 100)
	public void oneByOneTintedOpens(GameTestHelper helper) {
		hatch(helper, "spruce_tinted_door_1x1", Direction.SOUTH, false);
	}

	@GameTest(maxTicks = 100)
	public void newStylesOpen(GameTestHelper helper) {
		splitByHand(helper, "oak_split_lattice_door_2x2", Direction.NORTH);
	}

	@GameTest(maxTicks = 100)
	public void boardedDoorOpens(GameTestHelper helper) {
		singleInPlace(helper, "birch_boarded_door_2x2", Direction.WEST, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void windowedDoorOpens(GameTestHelper helper) {
		singleInPlace(helper, "dark_oak_windowed_door_1x2", Direction.EAST, DoorHingeSide.RIGHT);
	}

	@GameTest(maxTicks = 100)
	public void oneWideOpens(GameTestHelper helper) {
		singleInPlace(helper, "oak_door_1x2", Direction.NORTH, DoorHingeSide.RIGHT);
	}

	@GameTest(maxTicks = 100)
	public void oneWideArchedStoneOpens(GameTestHelper helper) {
		singleInPlace(helper, "stone_brick_door_1x3", Direction.EAST, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void twoWideSingleOpensLeft(GameTestHelper helper) {
		singleInPlace(helper, "oak_arched_door_2x3", Direction.WEST, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void twoWideSingleGateOpensRight(GameTestHelper helper) {
		singleInPlace(helper, "iron_gate_2x2", Direction.SOUTH, DoorHingeSide.RIGHT);
	}

	@GameTest(maxTicks = 100)
	public void twoWideSingleStaysShutWhenBlocked(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_door_2x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.RIGHT);
		BlockPos pillar = closedCell(facing, 1, 0).relative(facing);
		helper.setBlock(pillar, Blocks.STONE);
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 0, 0)))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, door, closedCells(door, facing), false))
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void oneWideDropsOne(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_door_1x4");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenExecute(() -> mine(helper, closedCell(facing, 0, 3), ItemStack.EMPTY))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, closedCells(door, facing));
				assertDropped(helper, door, 1);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void splitStaysShutWhenBlocked(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		BlockPos pillar = closedCell(facing, 2, 1).relative(facing);
		helper.setBlock(pillar, Blocks.STONE);
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, closedCells(door, facing), false);
				helper.assertBlockPresent(Blocks.STONE, pillar);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void splitFollowsRedstone(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x2");
		Direction facing = Direction.EAST;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		List<BlockPos> cells = closedCells(door, facing);
		BlockPos power = closedCell(facing, 0, 0).below();
		helper.startSequence()
			.thenExecute(() -> helper.setBlock(power, Blocks.REDSTONE_BLOCK))
			.thenIdle(4)
			.thenExecute(() -> assertDoor(helper, door, cells, true))
			.thenExecute(() -> helper.setBlock(power, Blocks.STONE))
			.thenIdle(4)
			.thenExecute(() -> assertDoor(helper, door, cells, false))
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void builtBesideSignalOpens(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		helper.setBlock(closedCell(facing, 1, 0).below(), Blocks.REDSTONE_BLOCK);
		build(helper, door, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenIdle(4)
			.thenExecute(() -> assertDoor(helper, door, closedCells(door, facing), true))
			.thenSucceed();
	}

	// ---- single doors ---------------------------------------------------------------------

	private static void singleByHand(GameTestHelper helper, String name, Direction facing, DoorHingeSide hinge) {
		GrandDoorBlock door = door(name);
		floor(helper);
		build(helper, door, facing, hinge);
		List<BlockPos> closed = closedCells(door, facing);
		List<BlockPos> open = openCells(door, facing, hinge);
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, open, true);
				for (BlockPos cell : closed) {
					if (!open.contains(cell)) {
						helper.assertBlockPresent(Blocks.AIR, cell);
					}
				}
			})
			.thenExecute(() -> use(helper, openCell(facing, hinge, 1, 1)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, closed, false);
				for (BlockPos cell : open) {
					if (!closed.contains(cell)) {
						helper.assertBlockPresent(Blocks.AIR, cell);
					}
				}
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void singleOpensLeftNorth(GameTestHelper helper) {
		singleByHand(helper, "oak_door_3x4", Direction.NORTH, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void singleOpensRightNorth(GameTestHelper helper) {
		singleByHand(helper, "oak_door_3x2", Direction.NORTH, DoorHingeSide.RIGHT);
	}

	@GameTest(maxTicks = 100)
	public void singleOpensLeftWest(GameTestHelper helper) {
		singleByHand(helper, "birch_door_3x3", Direction.WEST, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void singleOpensRightEast(GameTestHelper helper) {
		singleByHand(helper, "oak_door_3x4", Direction.EAST, DoorHingeSide.RIGHT);
	}

	@GameTest(maxTicks = 100)
	public void singleStaysShutWhenBlocked(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_door_3x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		BlockPos pillar = openCell(facing, DoorHingeSide.LEFT, 2, 0);
		helper.setBlock(pillar, Blocks.STONE);
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, closedCells(door, facing), false);
				helper.assertBlockPresent(Blocks.STONE, pillar);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void singleFollowsRedstone(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_door_3x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		// Under the far end: the cell above it is empty while the door is open.
		BlockPos power = closedCell(facing, 2, 0).below();
		helper.startSequence()
			.thenExecute(() -> helper.setBlock(power, Blocks.REDSTONE_BLOCK))
			.thenIdle(4)
			.thenExecute(() -> assertDoor(helper, door, openCells(door, facing, DoorHingeSide.LEFT), true))
			.thenExecute(() -> helper.setBlock(power, Blocks.STONE))
			.thenIdle(12)
			.thenExecute(() -> assertDoor(helper, door, closedCells(door, facing), false))
			.thenSucceed();
	}

	// ---- doors on the front face ----------------------------------------------------------

	/** Open cells of a door with front=true: every cell that carries leaf is one cell out. */
	private static List<BlockPos> frontOpenCells(GrandDoorBlock door, Direction facing, DoorHingeSide hinge) {
		boolean moves = !door.split() && door.width() > 2;
		int hingePart = hinge == DoorHingeSide.LEFT ? 0 : door.width() - 1;
		List<BlockPos> all = new ArrayList<>();
		for (int part = 0; part < door.width(); part++) {
			boolean carries = moves || (door.split() ? part == 0 || part == door.width() - 1 : part == hingePart);
			for (int row = 0; row < door.height(); row++) {
				BlockPos at = moves ? openCell(facing, hinge, part, row) : closedCell(facing, part, row);
				all.add(carries ? at.relative(facing) : at);
			}
		}
		return all;
	}

	private static void frontByHand(GameTestHelper helper, String name, Direction facing, DoorHingeSide hinge) {
		GrandDoorBlock door = door(name);
		floor(helper);
		build(helper, door, facing, hinge, true);
		List<BlockPos> closed = closedCells(door, facing);
		List<BlockPos> open = frontOpenCells(door, facing, hinge);
		helper.startSequence()
			.thenExecute(() -> {
				assertDoor(helper, door, closed, false);
				BlockPos cell = closed.get(0);
				AABB leaf = helper.getBlockState(cell).getShape(helper.getLevel(), helper.absolutePos(cell)).bounds();
				// The closed leaf lies against the face the door swings towards.
				double toFace = switch (facing) {
					case NORTH -> leaf.minZ;
					case SOUTH -> 1 - leaf.maxZ;
					case WEST -> leaf.minX;
					default -> 1 - leaf.maxX;
				};
				helper.assertTrue(Math.abs(toFace) < 1e-6, Component.literal("closed leaf should lie on the front face"));
			})
			.thenExecute(() -> use(helper, closed.get(0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, open, true);
				for (BlockPos cell : closed) {
					if (!open.contains(cell)) {
						helper.assertBlockPresent(Blocks.AIR, cell);
					}
				}
			})
			.thenExecute(() -> use(helper, open.get(0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, closed, false);
				for (BlockPos cell : open) {
					if (!closed.contains(cell)) {
						helper.assertBlockPresent(Blocks.AIR, cell);
					}
				}
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void frontSplitThreeWide(GameTestHelper helper) {
		frontByHand(helper, "oak_split_door_3x2", Direction.NORTH, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void frontArchedSplitFourWide(GameTestHelper helper) {
		frontByHand(helper, "stone_brick_split_door_4x3", Direction.EAST, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void frontDoubleDoor(GameTestHelper helper) {
		frontByHand(helper, "iron_split_gate_2x2", Direction.SOUTH, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void frontOneWide(GameTestHelper helper) {
		frontByHand(helper, "oak_arched_door_1x3", Direction.WEST, DoorHingeSide.RIGHT);
	}

	@GameTest(maxTicks = 100)
	public void frontSingleTwoWide(GameTestHelper helper) {
		frontByHand(helper, "oak_door_2x2", Direction.NORTH, DoorHingeSide.RIGHT);
	}

	@GameTest(maxTicks = 100)
	public void frontSingleThreeWide(GameTestHelper helper) {
		frontByHand(helper, "oak_door_3x2", Direction.NORTH, DoorHingeSide.LEFT);
	}

	@GameTest(maxTicks = 100)
	public void frontStaysShutWhenBlocked(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT, true);
		BlockPos pillar = closedCell(facing, 0, 1).relative(facing);
		helper.setBlock(pillar, Blocks.STONE);
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, door, closedCells(door, facing), false);
				helper.assertBlockPresent(Blocks.STONE, pillar);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void frontFollowsRedstone(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x2");
		Direction facing = Direction.WEST;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT, true);
		// Under an end column: the cell above it is empty while the door is open.
		BlockPos power = closedCell(facing, 0, 0).below();
		helper.startSequence()
			.thenExecute(() -> helper.setBlock(power, Blocks.REDSTONE_BLOCK))
			.thenIdle(4)
			.thenExecute(() -> assertDoor(helper, door, frontOpenCells(door, facing, DoorHingeSide.LEFT), true))
			.thenExecute(() -> helper.setBlock(power, Blocks.STONE))
			.thenIdle(12)
			.thenExecute(() -> assertDoor(helper, door, closedCells(door, facing), false))
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void breakingAnOpenFrontDoorDropsOne(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT, true);
		List<BlockPos> open = frontOpenCells(door, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> mine(helper, open.get(open.size() - 1), ItemStack.EMPTY))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, open);
				assertGone(helper, closedCells(door, facing));
				assertDropped(helper, door, 1);
			})
			.thenSucceed();
	}

	// ---- redstone that watches a door -----------------------------------------------------

	/** An observer looking at a door cell pulses when the door is opened by hand. */
	private static void observerSees(GameTestHelper helper, String name, boolean front) {
		GrandDoorBlock door = door(name);
		Direction facing = Direction.NORTH;
		Direction wall = facing.getClockWise();
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT, front);
		// West of the left column: an observer looking east at it, and a bulb behind the
		// observer that flips on every pulse.
		BlockPos watcher = closedCell(facing, 0, 0).relative(wall.getOpposite());
		BlockPos bulb = watcher.relative(wall.getOpposite());
		Block copperBulb = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("copper_bulb"));
		helper.setBlock(bulb, copperBulb);
		helper.setBlock(watcher, Blocks.OBSERVER.defaultBlockState().setValue(net.minecraft.world.level.block.ObserverBlock.FACING, wall));
		helper.startSequence()
			.thenIdle(10)
			.thenExecute(() -> helper.assertTrue(!helper.getBlockState(bulb).getValue(net.minecraft.world.level.block.CopperBulbBlock.LIT),
				Component.literal("the bulb should start dark")))
			.thenExecute(() -> use(helper, closedCell(facing, door.width() - 1, 0)))
			.thenIdle(10)
			.thenExecute(() -> helper.assertTrue(helper.getBlockState(bulb).getValue(net.minecraft.world.level.block.CopperBulbBlock.LIT),
				Component.literal("the observer should have seen the door open")))
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void observerSeesASplitDoorOpen(GameTestHelper helper) {
		observerSees(helper, "oak_split_door_3x2", false);
	}

	@GameTest(maxTicks = 100)
	public void observerSeesAFrontDoorOpen(GameTestHelper helper) {
		observerSees(helper, "oak_split_door_3x2", true);
	}

	@GameTest(maxTicks = 100)
	public void buttonOpensThenCloses(GameTestHelper helper) {
		GrandDoorBlock door = door("iron_split_gate_3x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		List<BlockPos> cells = closedCells(door, facing);
		// A wall block beside the door with a stone button on it, facing the way the door opens.
		BlockPos post = closedCell(facing, 0, 0).relative(facing.getCounterClockWise());
		BlockPos button = post.relative(facing);
		helper.setBlock(post, Blocks.STONE);
		helper.setBlock(button, Blocks.STONE_BUTTON.defaultBlockState()
			.setValue(net.minecraft.world.level.block.ButtonBlock.FACING, facing));
		helper.startSequence()
			.thenExecute(() -> use(helper, button))
			.thenIdle(4)
			.thenExecute(() -> assertDoor(helper, door, cells, true))
			.thenIdle(30)
			.thenExecute(() -> assertDoor(helper, door, cells, false))
			.thenSucceed();
	}

	// ---- two doors side by side -----------------------------------------------------------

	private static List<BlockPos> buildAt(GameTestHelper helper, GrandDoorBlock door, BlockPos origin, Direction facing, boolean front) {
		List<BlockPos> cells = new ArrayList<>();
		for (int part = 0; part < door.width(); part++) {
			for (int row = 0; row < door.height(); row++) {
				BlockState state = door.defaultBlockState().setValue(GrandDoorBlock.FACING, facing);
				if (!door.fence()) {
					state = state.setValue(GrandDoorBlock.FRONT, front);
				}
				state = inRow(door, state, row);
				if (door.partProperty() != null) {
					state = state.setValue(door.partProperty(), part);
				}
				BlockPos cell = origin.relative(facing.getClockWise(), part).above(row);
				helper.setBlock(cell, state);
				cells.add(cell);
			}
		}
		return cells;
	}

	/**
	 * Two double doors either side of a mast, each with a redstone block behind it, as on the
	 * warship's forecastle. Both lose their power in one go and both must close.
	 */
	private static void twoDoorsLosePower(GameTestHelper helper, boolean front, boolean asOneFill) {
		GrandDoorBlock door = door("dark_oak_split_door_2x2");
		Direction facing = Direction.WEST;
		floor(helper);
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.OAK_LOG);
		helper.setBlock(new BlockPos(4, 2, 3), Blocks.OAK_LOG);
		List<BlockPos> first = buildAt(helper, door, new BlockPos(4, 1, 5), facing, front);
		List<BlockPos> second = buildAt(helper, door, new BlockPos(4, 1, 2), facing, front);
		BlockPos powerFirst = new BlockPos(5, 1, 5);
		BlockPos powerSecond = new BlockPos(5, 1, 2);
		helper.startSequence()
			.thenExecute(() -> {
				helper.setBlock(powerFirst, Blocks.REDSTONE_BLOCK);
				helper.setBlock(powerSecond, Blocks.REDSTONE_BLOCK);
			})
			.thenIdle(12)
			.thenExecute(() -> {
				for (BlockPos power : List.of(powerFirst, powerSecond)) {
					helper.assertBlockPresent(Blocks.REDSTONE_BLOCK, power);
				}
				helper.assertTrue(first.stream().noneMatch(cell -> helper.getBlockState(cell).is(door) && !helper.getBlockState(cell).getValue(GrandDoorBlock.OPEN)),
					Component.literal("the first door should be open"));
				helper.assertTrue(second.stream().noneMatch(cell -> helper.getBlockState(cell).is(door) && !helper.getBlockState(cell).getValue(GrandDoorBlock.OPEN)),
					Component.literal("the second door should be open"));
			})
			.thenExecute(() -> {
				if (asOneFill) {
					// What /fill does: every block first, without telling anyone, then the updates.
					for (BlockPos power : List.of(powerFirst, powerSecond)) {
						helper.getLevel().setBlock(helper.absolutePos(power), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
					for (BlockPos power : List.of(powerFirst, powerSecond)) {
						helper.getLevel().updateNeighborsAt(helper.absolutePos(power), Blocks.AIR);
					}
				} else {
					helper.setBlock(powerFirst, Blocks.AIR);
					helper.setBlock(powerSecond, Blocks.AIR);
				}
			})
			.thenIdle(20)
			.thenExecute(() -> {
				assertDoor(helper, door, first, false);
				assertDoor(helper, door, second, false);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void twoDoorsCloseTogether(GameTestHelper helper) {
		twoDoorsLosePower(helper, false, false);
	}

	@GameTest(maxTicks = 100)
	public void twoDoorsCloseTogetherAfterAFill(GameTestHelper helper) {
		twoDoorsLosePower(helper, false, true);
	}

	@GameTest(maxTicks = 100)
	public void twoFrontDoorsCloseTogether(GameTestHelper helper) {
		twoDoorsLosePower(helper, true, false);
	}

	@GameTest(maxTicks = 100)
	public void twoFrontDoorsCloseTogetherAfterAFill(GameTestHelper helper) {
		twoDoorsLosePower(helper, true, true);
	}

	// ---- copper ---------------------------------------------------------------------------

	/** Turning one cell into its twin (what an axe, honeycomb or time does) turns the whole door. */
	private static void becomes(GameTestHelper helper, String from, String to, boolean open) {
		GrandDoorBlock door = door(from);
		GrandDoorBlock twin = door(to);
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		List<BlockPos> cells = closedCells(door, facing);
		BlockPos changed = closedCell(facing, door.width() - 1, 1);
		helper.startSequence()
			.thenExecute(() -> {
				if (open) {
					use(helper, cells.get(0));
				}
			})
			.thenIdle(2)
			.thenExecute(() -> helper.setBlock(changed, twin.withPropertiesOf(helper.getBlockState(changed))))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, twin, cells, open);
				assertDropped(helper, door, 0);
				assertDropped(helper, twin, 0);
			})
			.thenExecute(() -> use(helper, cells.get(0)))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, twin, cells, !open))
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void copperWeathersAsOneDoor(GameTestHelper helper) {
		becomes(helper, "copper_split_door_3x3", "exposed_copper_split_door_3x3", false);
	}

	@GameTest(maxTicks = 100)
	public void copperIsWaxedAsOneDoor(GameTestHelper helper) {
		becomes(helper, "weathered_copper_arched_split_door_4x3",
			"waxed_weathered_copper_arched_split_door_4x3", true);
	}

	@GameTest(maxTicks = 100)
	public void copperIsScrapedAsOneDoor(GameTestHelper helper) {
		becomes(helper, "oxidized_copper_door_2x2", "weathered_copper_door_2x2", false);
	}

	@GameTest(maxTicks = 100)
	public void glazedDoorOpens(GameTestHelper helper) {
		splitByHand(helper, "oak_arched_split_glazed_door_3x3", Direction.NORTH);
	}

	// ---- villagers ------------------------------------------------------------------------

	/** A room cut in two by a wall with a door in it; a villager has to get to the other half. */
	private static void villagerCrosses(GameTestHelper helper, String name, boolean front, boolean shouldCross) {
		GrandDoorBlock door = door(name);
		Direction facing = Direction.NORTH;
		floor(helper);
		for (int x = 0; x < 8; x++) {
			for (int y = 1; y <= 4; y++) {
				for (int z = 0; z < 8; z++) {
					if (x == 0 || x == 7 || z == 0 || z == 7 || z == ORIGIN.getZ()) {
						helper.setBlock(new BlockPos(x, y, z), Blocks.GLASS);
					}
				}
			}
		}
		for (BlockPos cell : closedCells(door, facing)) {
			helper.setBlock(cell, Blocks.AIR);
		}
		build(helper, door, facing, DoorHingeSide.LEFT, front);
		BlockPos start = new BlockPos(4, 1, 5);
		BlockPos goal = new BlockPos(4, 1, 1);
		var villager = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.VILLAGER, start);
		helper.walkTo(villager, goal, 0.6F);
		if (shouldCross) {
			helper.succeedWhen(() -> helper.assertTrue(villager.blockPosition().getZ() < helper.absolutePos(ORIGIN).getZ(),
				Component.literal("the villager should get through the door")));
		} else {
			helper.runAfterDelay(150, () -> {
				helper.assertTrue(villager.blockPosition().getZ() > helper.absolutePos(ORIGIN).getZ(),
					Component.literal("the villager should not get through this door"));
				assertDoor(helper, door, closedCells(door, facing), false);
				helper.succeed();
			});
		}
	}

	@GameTest(maxTicks = 300)
	public void villagerOpensAWoodenDoor(GameTestHelper helper) {
		villagerCrosses(helper, "oak_split_door_3x2", false, true);
	}

	@GameTest(maxTicks = 300)
	public void villagerOpensAOneWideDoor(GameTestHelper helper) {
		villagerCrosses(helper, "spruce_door_1x2", false, true);
	}

	@GameTest(maxTicks = 300)
	public void villagerOpensAFrontDoor(GameTestHelper helper) {
		villagerCrosses(helper, "oak_split_glazed_door_2x3", true, true);
	}

	@GameTest(maxTicks = 300)
	public void villagerLeavesAnIronDoorShut(GameTestHelper helper) {
		villagerCrosses(helper, "iron_split_door_3x2", false, false);
	}

	// ---- breaking -------------------------------------------------------------------------

	@GameTest(maxTicks = 100)
	public void breakingAnyCellDropsOne(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x4");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenExecute(() -> mine(helper, closedCell(facing, 1, 2), ItemStack.EMPTY))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, closedCells(door, facing));
				assertDropped(helper, door, 1);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void breakingTheAnchorDropsOne(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x2");
		Direction facing = Direction.SOUTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenExecute(() -> mine(helper, closedCell(facing, 0, 0), ItemStack.EMPTY))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, closedCells(door, facing));
				assertDropped(helper, door, 1);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void breakingAnOpenSingleDropsOne(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_door_3x2");
		Direction facing = Direction.NORTH;
		DoorHingeSide hinge = DoorHingeSide.RIGHT;
		floor(helper);
		build(helper, door, facing, hinge);
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> mine(helper, openCell(facing, hinge, 0, 1), ItemStack.EMPTY))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, openCells(door, facing, hinge));
				assertGone(helper, closedCells(door, facing));
				assertDropped(helper, door, 1);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void stoneNeedsAPickaxe(GameTestHelper helper) {
		GrandDoorBlock door = door("stone_brick_split_door_3x3");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenExecute(() -> mine(helper, closedCell(facing, 2, 1), new ItemStack(Items.IRON_PICKAXE)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, closedCells(door, facing));
				assertDropped(helper, door, 1);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void stoneByHandDropsNothing(GameTestHelper helper) {
		GrandDoorBlock door = door("stone_brick_split_door_3x3");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenExecute(() -> mine(helper, closedCell(facing, 2, 1), ItemStack.EMPTY))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, closedCells(door, facing));
				assertDropped(helper, door, 0);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void replacingOneCellRemovesTheDoor(GameTestHelper helper) {
		GrandDoorBlock door = door("oak_split_door_3x2");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, door, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenExecute(() -> helper.setBlock(closedCell(facing, 1, 1), Blocks.AIR))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, closedCells(door, facing));
				assertDropped(helper, door, 0);
			})
			.thenSucceed();
	}

	// ---- fence gates ----------------------------------------------------------------------

	@GameTest(maxTicks = 100)
	public void splitFenceGateOpensInPlace(GameTestHelper helper) {
		GrandDoorBlock gate = door("oak_split_fence_gate_3x1");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, gate, facing, DoorHingeSide.LEFT);
		List<BlockPos> cells = closedCells(gate, facing);
		BlockPos end = closedCell(facing, 0, 0);
		helper.startSequence()
			.thenExecute(() -> {
				assertDoor(helper, gate, cells, false);
				BlockState state = helper.getBlockState(end);
				helper.assertTrue(!state.hasProperty(GrandDoorBlock.FRONT), Component.literal("a fence gate has no front"));
				AABB shut = state.getCollisionShape(helper.getLevel(), helper.absolutePos(end)).bounds();
				helper.assertTrue(Math.abs(shut.getYsize() - 1.5) < 1e-6, Component.literal("a fence gate is 1.5 tall to walk into, was " + shut.getYsize()));
				AABB outline = state.getShape(helper.getLevel(), helper.absolutePos(end)).bounds();
				helper.assertTrue(Math.abs(outline.getYsize() - 1.0) < 1e-6, Component.literal("a fence gate looks 1 tall"));
			})
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, gate, cells, true);
				AABB leaf = helper.getBlockState(end).getCollisionShape(helper.getLevel(), helper.absolutePos(end)).bounds();
				helper.assertTrue(Math.abs(leaf.getZsize() - 1.5) < 1e-6, Component.literal("open leaf should be 1.5 long, was " + leaf.getZsize()));
				BlockPos middle = closedCell(facing, 1, 0);
				helper.assertTrue(helper.getBlockState(middle).getCollisionShape(helper.getLevel(), helper.absolutePos(middle)).isEmpty(),
					Component.literal("the middle of an open fence gate should be free"));
			})
			.thenExecute(() -> use(helper, end))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, gate, cells, false))
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void singleFenceGateSwingsItsCellsOut(GameTestHelper helper) {
		GrandDoorBlock gate = door("oak_fence_gate_2x1");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, gate, facing, DoorHingeSide.LEFT);
		List<BlockPos> closed = closedCells(gate, facing);
		List<BlockPos> open = List.of(ORIGIN, ORIGIN.relative(facing));
		helper.startSequence()
			.thenExecute(() -> use(helper, closedCell(facing, 1, 0)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, gate, open, true);
				helper.assertBlockPresent(Blocks.AIR, closedCell(facing, 1, 0));
			})
			.thenExecute(() -> use(helper, ORIGIN.relative(facing)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertDoor(helper, gate, closed, false);
				helper.assertBlockPresent(Blocks.AIR, ORIGIN.relative(facing));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void fenceGateWithSomethingInFrontStaysShut(GameTestHelper helper) {
		GrandDoorBlock gate = door("iron_split_fence_gate_2x1");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, gate, facing, DoorHingeSide.LEFT);
		helper.setBlock(ORIGIN.relative(facing), Blocks.STONE);
		helper.startSequence()
			.thenExecute(() -> use(helper, ORIGIN))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, gate, closedCells(gate, facing), false))
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void fencesAndBarsJoinAFenceGate(GameTestHelper helper) {
		GrandDoorBlock gate = door("oak_split_fence_gate_2x1");
		Direction facing = Direction.NORTH;
		BlockPos west = closedCell(facing, -1, 0);
		BlockPos east = closedCell(facing, 2, 0);
		BlockPos before = ORIGIN.relative(facing);
		floor(helper);
		helper.setBlock(west, Blocks.OAK_FENCE);
		helper.setBlock(east, Blocks.IRON_BARS);
		helper.setBlock(before, Blocks.OAK_FENCE);
		build(helper, gate, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenIdle(2)
			.thenExecute(() -> {
				helper.assertTrue(helper.getBlockState(west).getValue(BlockStateProperties.EAST), Component.literal("the fence beside the gate should join it"));
				helper.assertTrue(helper.getBlockState(east).getValue(BlockStateProperties.WEST), Component.literal("the bars beside the gate should join it"));
				helper.assertTrue(!helper.getBlockState(before).getValue(BlockStateProperties.SOUTH), Component.literal("a fence in front of the gate should not join it"));
			})
			.thenExecute(() -> helper.setBlock(ORIGIN, Blocks.AIR))
			.thenIdle(2)
			.thenExecute(() -> {
				helper.assertTrue(!helper.getBlockState(west).getValue(BlockStateProperties.EAST), Component.literal("the fence lets go when the gate is gone"));
				helper.assertTrue(!helper.getBlockState(east).getValue(BlockStateProperties.WEST), Component.literal("the bars let go when the gate is gone"));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void wallJoinsAFenceGateAndTheFreeEndLetsGo(GameTestHelper helper) {
		GrandDoorBlock gate = door("spruce_fence_gate_2x1");
		Direction facing = Direction.NORTH;
		BlockPos west = closedCell(facing, -1, 0);
		BlockPos east = closedCell(facing, 2, 0);
		floor(helper);
		helper.setBlock(west, Blocks.COBBLESTONE_WALL);
		helper.setBlock(east, Blocks.SPRUCE_FENCE);
		build(helper, gate, facing, DoorHingeSide.LEFT);
		helper.startSequence()
			.thenIdle(2)
			.thenExecute(() -> {
				helper.assertTrue(helper.getBlockState(west).getValue(BlockStateProperties.EAST_WALL) != WallSide.NONE, Component.literal("the wall beside the gate should join it"));
				helper.assertTrue(helper.getBlockState(east).getValue(BlockStateProperties.WEST), Component.literal("the fence at the free end should join the shut gate"));
			})
			.thenExecute(() -> use(helper, ORIGIN))
			.thenIdle(2)
			.thenExecute(() -> {
				helper.assertTrue(helper.getBlockState(west).getValue(BlockStateProperties.EAST_WALL) != WallSide.NONE, Component.literal("the wall stays joined to the hinge end"));
				helper.assertTrue(!helper.getBlockState(east).getValue(BlockStateProperties.WEST), Component.literal("the fence lets go of the end that swung away"));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void fenceGateFollowsRedstoneAndDropsOne(GameTestHelper helper) {
		GrandDoorBlock gate = door("birch_split_fence_gate_3x1");
		Direction facing = Direction.NORTH;
		floor(helper);
		build(helper, gate, facing, DoorHingeSide.LEFT);
		List<BlockPos> cells = closedCells(gate, facing);
		BlockPos power = closedCell(facing, 1, 0).relative(facing.getOpposite());
		helper.startSequence()
			.thenExecute(() -> helper.setBlock(power, Blocks.REDSTONE_BLOCK))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, gate, cells, true))
			.thenExecute(() -> helper.setBlock(power, Blocks.AIR))
			.thenIdle(2)
			.thenExecute(() -> assertDoor(helper, gate, cells, false))
			.thenExecute(() -> mine(helper, closedCell(facing, 2, 0), new ItemStack(Items.IRON_AXE)))
			.thenIdle(2)
			.thenExecute(() -> {
				assertGone(helper, cells);
				assertDropped(helper, gate, 1);
			})
			.thenSucceed();
	}

	// ---- the recipe book ------------------------------------------------------------------
	// A mock player has no connection to send a recipe book to, so these read the unlock
	// advancements the game loaded and ask them what they wait for.

	/** True if holding {@code item} unlocks the recipe of {@code name}, and nothing else does. */
	private static boolean unlocks(GameTestHelper helper, Player player, String path, net.minecraft.world.item.Item item) {
		var holder = helper.getLevel().getServer().getAdvancements().get(Identifier.fromNamespaceAndPath("granddoors", path));
		if (holder == null) {
			throw new IllegalStateException("no advancement granddoors:" + path);
		}
		String name = path.substring(path.lastIndexOf('/') + 1);
		var recipes = holder.value().rewards().recipes();
		if (recipes.size() != 1 || !recipes.get(0).identifier().equals(Identifier.fromNamespaceAndPath("granddoors", name))) {
			throw new IllegalStateException(path + " should reward its own recipe, gives " + recipes);
		}
		var criterion = holder.value().criteria().get("has_the_door");
		ItemStack stack = new ItemStack(item);
		player.getInventory().clearContent();
		player.getInventory().add(stack.copy());
		return criterion.triggerInstance() instanceof net.minecraft.advancements.triggers.InventoryChangeTrigger.TriggerInstance held
			&& held.matches(player.getInventory(), stack, 0, 35, 1);
	}

	@GameTest(maxTicks = 100)
	public void recipesUnlockAStepAtATime(GameTestHelper helper) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		helper.assertTrue(unlocks(helper, player, "recipes/wood/oak_door_1x2", Items.OAK_DOOR), Component.literal("an oak door unlocks the oak Grand Door 1x2"));
		helper.assertTrue(unlocks(helper, player, "recipes/glass/oak_glazed_door_1x2", Items.OAK_DOOR), Component.literal("an oak door unlocks the glazed oak 1x2"));
		helper.assertTrue(unlocks(helper, player, "recipes/wood/oak_door_1x1", Items.OAK_TRAPDOOR), Component.literal("an oak trapdoor unlocks the oak 1x1"));
		helper.assertTrue(!unlocks(helper, player, "recipes/wood/oak_split_door_3x2", Items.OAK_DOOR), Component.literal("the wide doors wait for the first Grand Door"));
		helper.assertTrue(!unlocks(helper, player, "recipes/wood/spruce_door_1x2", Items.OAK_DOOR), Component.literal("an oak door unlocks no spruce door"));
		helper.assertTrue(unlocks(helper, player, "recipes/wood/oak_split_door_3x2", door("oak_door_1x2").asItem()), Component.literal("the first Grand Door unlocks the wide ones"));
		helper.assertTrue(unlocks(helper, player, "recipes/wood/oak_arched_door_1x4", door("oak_door_1x2").asItem()), Component.literal("the first Grand Door unlocks the arched ones"));
		helper.assertTrue(!unlocks(helper, player, "recipes/fences/oak_split_fence_gate_3x1", door("oak_door_1x2").asItem()), Component.literal("fence gates wait for a fence gate"));
		helper.assertTrue(unlocks(helper, player, "recipes/fences/oak_split_fence_gate_3x1", Items.OAK_FENCE_GATE), Component.literal("an oak fence gate unlocks the wide oak fence gates"));
		helper.assertTrue(unlocks(helper, player, "recipes/stone_metal/iron_door_1x2", Items.IRON_DOOR), Component.literal("an iron door unlocks the iron Grand Door"));
		var hint = helper.getLevel().getServer().getAdvancements().get(Identifier.fromNamespaceAndPath("granddoors", "wider_than_a_door"));
		helper.assertTrue(hint != null && hint.value().display().isPresent(), Component.literal("the hint advancement is shown in the advancements screen"));
		helper.succeed();
	}

	private static java.util.Optional<net.minecraft.world.item.crafting.RecipeHolder<?>> recipe(GameTestHelper helper, String name) {
		return helper.getLevel().getServer().getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(
			net.minecraft.core.registries.Registries.RECIPE, Identifier.fromNamespaceAndPath("granddoors", name)));
	}

	@GameTest(maxTicks = 100)
	public void recipesSitWithVanillasDoors(GameTestHelper helper) {
		var door = recipe(helper, "oak_split_door_3x2").orElseThrow().value();
		helper.assertTrue(door instanceof net.minecraft.world.item.crafting.CraftingRecipe crafting
			&& crafting.category() == net.minecraft.world.item.crafting.CraftingBookCategory.REDSTONE,
			Component.literal("a Grand Door's recipe is in the Redstone tab of the recipe book, with vanilla's doors"));
		var cut = recipe(helper, "iron_arched_split_door_3x3_from_iron_split_door_3x3_stonecutting");
		helper.assertTrue(cut.isPresent() && cut.get().value() instanceof net.minecraft.world.item.crafting.StonecutterRecipe,
			Component.literal("the stonecutter turns an iron door into its arched twin"));
		helper.assertTrue(recipe(helper, "cobblestone_door_3x3_from_cobblestone_split_door_3x3_stonecutting").isPresent(),
			Component.literal("the stonecutter turns a split stone door into the one-leaf one"));
		helper.assertTrue(recipe(helper, "oak_arched_door_1x3_from_oak_door_1x3_stonecutting").isEmpty(),
			Component.literal("wooden doors stay on the crafting table"));
		helper.assertTrue(recipe(helper, "iron_door_2x3_from_iron_door_1x3_stonecutting").isEmpty(),
			Component.literal("the stonecutter never makes a door bigger"));
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void eachMaterialStartsACreativeRow(GameTestHelper helper) {
		var level = helper.getLevel();
		var tab = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.fromNamespaceAndPath("granddoors", "wood"));
		helper.assertTrue(tab != null, Component.literal("there is a wood tab"));
		tab.buildContents(new net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), false, level.registryAccess()));
		var items = new java.util.ArrayList<>(tab.getDisplayItems());
		helper.assertTrue(items.get(0).is(door("oak_door_1x2").asItem()), Component.literal("the wood tab opens on the oak 1x2"));
		helper.assertTrue(items.get(18).is(door("spruce_door_1x2").asItem()), Component.literal("spruce starts the third row: oak fills two rows of nine"));
		helper.assertTrue(items.get(items.size() - 1).is(door("warped_door_1x1").asItem()), Component.literal("the doors of one block close the tab"));
		helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.fromNamespaceAndPath("granddoors", "arched_wood")) == null,
			Component.literal("the arched wooden doors are in the wood tab, not a tab of their own"));
		helper.succeed();
	}
}

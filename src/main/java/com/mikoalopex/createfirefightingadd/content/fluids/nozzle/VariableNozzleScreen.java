package com.mikoalopex.createfirefightingadd.content.fluids.nozzle;

import java.math.BigDecimal;
import java.util.List;

import com.mikoalopex.createfirefightingadd.CreateFireFightingAdd;
import com.simibubi.create.foundation.gui.AllGuiTextures;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

import org.lwjgl.glfw.GLFW;

public class VariableNozzleScreen extends AbstractContainerScreen<VariableNozzleMenu> {
	private static final ResourceLocation PANEL = CreateFireFightingAdd.path("textures/gui/variable_nozzle/variable_nozzle.png");
	private static final ResourceLocation SLIDER = CreateFireFightingAdd.path("textures/gui/variable_nozzle/slider.png");
	private static final ResourceLocation SLOT = ResourceLocation.withDefaultNamespace("container/slot");
	private static final String[] ROW_LABELS = {"v", "h", "extension"};
	private static final String[] STEP_LABELS = {"V", "H", "px"};
	private static final int WHITE = 0xffffff, LIGHT_GRAY = 0xe0e0e0, DARK_GRAY = 0x333333;
	private static final int TRACK_X = 9, TRACK_WIDTH = 127, KNOB_WIDTH = 7;
	private static final int TRAVEL = TRACK_WIDTH - KNOB_WIDTH;
	private static final int SYNC_GRACE_TICKS = 10;
	private static final int CONFIRM_X = 253, CONFIRM_Y = 136;
	private final EditBox[] fields = new EditBox[VariableNozzleControls.FIELD_COUNT];
	private final boolean[] edited = new boolean[fields.length];
	private final int[] preview = new int[fields.length];
	private final int[] awaitingSync = new int[fields.length];
	private final String[] limits = new String[ROW_LABELS.length];
	private int dragging = -1;
	private double grabOffset;
	private int lastSent;

	public VariableNozzleScreen(VariableNozzleMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		imageWidth = 287;
		imageHeight = 240;
		for (int row = 0; row < ROW_LABELS.length; row++)
			limits[row] = format(VariableNozzleControls.fromFraction(row, 0)) + "–"
				+ format(VariableNozzleControls.fromFraction(row, 1)) + (row == 2 ? "px" : "°");
	}

	private static Component label(String key, Object... args) {
		return Component.translatable("createfirefightingadd.variable_nozzle." + key, args);
	}

	private static String format(int value) {
		return BigDecimal.valueOf(value, 2).stripTrailingZeros().toPlainString();
	}

	private static int stepX(int row) { return 62 + row * 68; }

	@Override
	protected void init() {
		super.init();
		if (menu.nozzle == null) return;
		for (int i = 0; i < fields.length; i++) {
			int row = i % ROW_LABELS.length;
			int field = i;
			boolean step = i >= ROW_LABELS.length;
			EditBox box = new EditBox(font, leftPos + (step ? stepX(row) : 139),
				topPos + (step ? 137 : VariableNozzleMenu.rowY(row)), 40, 16,
				label(step ? "step_field" : "value", label(ROW_LABELS[row])));
			box.setTextColor(WHITE);
			if (step)
				box.setFormatter((text, offset) -> Component.literal(text)
					.withStyle(style -> style.withBold(!box.isFocused())).getVisualOrderText());
			box.setMaxLength(10);
			box.setFilter(text -> text.matches("-?[0-9]*([.][0-9]*)?"));
			if (fields[i] == null) preview[i] = menu.nozzle.value(i);
			box.setValue(edited[i] ? fields[i].getValue() : format(preview[i]));
			box.setResponder(text -> edited[field] = true);
			fields[i] = addRenderableWidget(box);
		}
	}

	private void showValue(int field, int value) {
		preview[field] = value;
		fields[field].setValue(format(value));
		edited[field] = false;
	}

	private void send(int field, int value) {
		minecraft.gameMode.handleInventoryButtonClick(menu.containerId, field * VariableNozzleMenu.VALUE_STRIDE + value);
		awaitingSync[field] = SYNC_GRACE_TICKS;
	}

	private void commit(int field) {
		if (!edited[field]) return;
		try {
			double input = Double.parseDouble(fields[field].getValue());
			int value = VariableNozzleControls.clamp(field, (int) Math.round(Math.clamp(input, 0, 80) * 100));
			showValue(field, value);
			send(field, value);
		} catch (NumberFormatException ignored) {
			showValue(field, preview[field]);
		}
	}

	private double knobX(int row) {
		return TRACK_X + TRAVEL * VariableNozzleControls.fraction(row, preview[row]);
	}

	private void slide(double mouseX) {
		double fraction = (mouseX - leftPos - TRACK_X - grabOffset) / TRAVEL;
		int value = VariableNozzleControls.fromFraction(dragging, fraction);
		if (value != preview[dragging]) showValue(dragging, value);
	}

	private void flushDrag() {
		if (dragging >= 0 && lastSent != preview[dragging]) {
			lastSent = preview[dragging];
			send(dragging, lastSent);
		}
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		flushDrag();
		for (int i = 0; i < fields.length; i++) {
			EditBox box = fields[i];
			if (box == null || i == dragging || box.isFocused()) continue;
			if (edited[i]) commit(i);
			int value = menu.nozzle.value(i);
			if (value == preview[i]) awaitingSync[i] = 0;
			else if (awaitingSync[i] > 0) awaitingSync[i]--;
			else showValue(i, value);
		}
	}

	private boolean overConfirm(double x, double y) {
		return isHovering(CONFIRM_X, CONFIRM_Y, 18, 18, x, y);
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		for (int i = 0; i < fields.length; i++) {
			EditBox box = fields[i];
			if (box != null && box.isFocused() && !box.isMouseOver(x, y)) {
				commit(i);
				setFocused(null);
			}
		}
		if (button == 0 && overConfirm(x, y)) {
			onClose();
			return true;
		}
		for (EditBox box : fields)
			if (box != null && box.isMouseOver(x, y)) {
				setFocused(box);
				return box.mouseClicked(x, y, button);
			}
		if (button == 0 && menu.nozzle != null && menu.getCarried().isEmpty()) {
			for (int row = 0; row < ROW_LABELS.length; row++) {
				if (!isHovering(TRACK_X, VariableNozzleMenu.rowY(row) + 7, TRACK_WIDTH, 12, x, y)) continue;
				dragging = row;
				lastSent = preview[row];
				double offset = x - leftPos - knobX(row);
				grabOffset = offset >= 0 && offset < KNOB_WIDTH ? offset : KNOB_WIDTH / 2.0;
				slide(x);
				return true;
			}
		}
		return super.mouseClicked(x, y, button);
	}

	@Override
	public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
		if (dragging < 0 || button != 0) return super.mouseDragged(x, y, button, dx, dy);
		slide(x);
		return true;
	}

	@Override
	public boolean mouseReleased(double x, double y, int button) {
		if (dragging < 0 || button != 0) return super.mouseReleased(x, y, button);
		slide(x);
		flushDrag();
		dragging = -1;
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		for (int i = 0; i < fields.length; i++) {
			EditBox box = fields[i];
			if (box == null || !box.isFocused()) continue;
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
				commit(i);
				setFocused(null);
				return true;
			}
			if (key != GLFW.GLFW_KEY_ESCAPE && key != GLFW.GLFW_KEY_TAB) {
				box.keyPressed(key, scan, modifiers);
				return true;
			}
		}
		return super.keyPressed(key, scan, modifiers);
	}

	@Override
	public void onClose() {
		flushDrag();
		for (int i = 0; i < fields.length; i++) commit(i);
		super.onClose();
	}

	@Override
	protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
		g.drawString(font, title.copy().withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD), 9, 6, WHITE);
		g.drawString(font, label("step").copy().withStyle(ChatFormatting.BOLD), 10, 141, DARK_GRAY, false);
		for (int row = 0; row < ROW_LABELS.length; row++) {
			int y = VariableNozzleMenu.rowY(row);
			g.drawString(font, label(ROW_LABELS[row]), TRACK_X, y - 2, WHITE);
			g.drawString(font, limits[row], TRACK_X + TRACK_WIDTH - font.width(limits[row]), y - 2, LIGHT_GRAY);
			g.drawString(font, "+", 183, y + 4, WHITE);
			g.drawString(font, "-", 229, y + 4, WHITE);
			g.drawString(font, STEP_LABELS[row], stepX(row) - 4 - font.width(STEP_LABELS[row]), 141, DARK_GRAY, false);
		}
	}

	@Override
	protected void renderBg(GuiGraphics g, float partial, int x, int y) {
		int l = leftPos, t = topPos;
		g.blit(PANEL, l, t, 0, 0, 287, 162, 287, 179);
		for (int row = 0; row < ROW_LABELS.length; row++) {
			int sy = t + VariableNozzleMenu.rowY(row);
			g.blit(SLIDER, l + TRACK_X, sy + 9, 0, 0, TRACK_WIDTH, 8, 128, 128);
			g.blit(SLIDER, l + (int) Math.round(knobX(row)), sy + 7, 0, 9, KNOB_WIDTH, 12, 128, 128);
			for (int col = 0; col < 4; col++)
				g.blitSprite(SLOT, l + VariableNozzleMenu.slotX(col) - 1, sy - 1, 18, 18);
		}
		if (overConfirm(x, y))
			g.fill(l + CONFIRM_X, t + CONFIRM_Y, l + CONFIRM_X + 18, t + CONFIRM_Y + 18, 0x55ffffff);

		// Crop the inventory margins to fit a 240-pixel viewport.
		int ix = l + VariableNozzleMenu.INVENTORY_X, iy = t + VariableNozzleMenu.INVENTORY_Y;
		ResourceLocation inventory = AllGuiTextures.PLAYER_INVENTORY.getLocation();
		g.blit(inventory, ix, iy, 0, 0, 176, 2);
		g.blit(inventory, ix, iy + 2, 0, 17, 176, 76);
		g.blit(inventory, ix, iy + 78, 0, 99, 176, 1);
	}

	@Override
	public void render(GuiGraphics g, int x, int y, float partial) {
		super.render(g, x, y, partial);
		renderTooltip(g, x, y);
		if (hoveredSlot != null && hoveredSlot.index >= 36 && !hoveredSlot.hasItem()) {
			boolean positive = (hoveredSlot.index - 36) % 4 < 2;
			Component channel = label(positive ? "increase" : "decrease", label(ROW_LABELS[(hoveredSlot.index - 36) / 4]));
			g.renderComponentTooltip(font, List.of(channel, label("hint"), label("clear")), x, y);
		}
	}
}

package nx.pingwheel.common.client.spatial;

import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * List-only gesture state. The controller remains the sole pointer owner: this
 * adapter retains only bounded exterior-side progress and the independent wheel
 * fraction/lock. All geometry is unanimated controller-space geometry.
 */
public final class InventoryGesture {

	public enum Action { NONE, BACK, FORWARD }

	private static final double WHEEL_UNLOCK = 14.0;
	private static final double CONE_TANGENT = Math.tan(Math.toRadians(25.0));
	private final InventoryListModel list;
	private final double deadzone;
	private final double stroke;
	private final boolean backHoverEnabled;
	private double backSign;
	private double horizontalProgress;
	private double wheelRemainder;
	private double wheelUnlockTravel;
	private boolean wheelLocked;

	public InventoryGesture(InventoryListModel list, double deadzone, double stroke, boolean backHoverEnabled) {
		this.list = Objects.requireNonNull(list, "list");
		if (!Double.isFinite(deadzone) || deadzone < 0 || !Double.isFinite(stroke) || stroke <= deadzone)
			throw new IllegalArgumentException("invalid side thresholds");
		this.deadzone = deadzone;
		this.stroke = stroke;
		this.backHoverEnabled = backHoverEnabled;
	}

	public void begin(InventoryListModel.Direction direction) {
		backSign = Objects.requireNonNull(direction).back() == InventoryListModel.Side.LEFT ? -1 : 1;
		rebase();
	}

	/** A surface handoff is not physical movement and never releases held Back. */
	public void rebase() {
		horizontalProgress = 0;
		wheelRemainder = 0;
		wheelUnlockTravel = 0;
		wheelLocked = false;
	}

	/** Ignore only this sample's near-vertical dx, not previously earned side progress. */
	public double horizontalDelta(double dx, double dy) {
		if (!Double.isFinite(dx) || !Double.isFinite(dy)) return 0;
		return dy != 0 && Math.abs(dx) <= Math.abs(dy) * CONE_TANGENT ? 0 : dx;
	}

	/** Applies a one-to-one mapping between raw GUI input and pointer displacement. */
	public Action moveHorizontal(double rawDx, double beforeX, double afterX, double panelLeft, double panelRight,
		@Nullable SpatialController.Viewport viewport) {
		return moveHorizontal(rawDx, rawDx, beforeX, afterX, panelLeft, panelRight, viewport, 1.0);
	}

	/**
	 * Admit visible travel outside the panel, plus unspent raw input at its
	 * corresponding screen edge. An unreachable panel edge uses that screen edge
	 * as its boundary. Alignment never calls this method.
	 */
	Action moveHorizontal(double rawDx, double requestedDx, double beforeX, double afterX,
		double panelLeft, double panelRight, @Nullable SpatialController.Viewport viewport, double pointerSensitivity) {
		if (!Double.isFinite(rawDx) || requestedDx == 0) return Action.NONE;
		// Mirror leftward samples so both sides use the same increasing coordinate.
		boolean rightward = rawDx > 0;
		double direction = rightward ? 1 : -1;
		double before = direction * beforeX, after = direction * afterX;
		double near = rightward ? panelLeft : -panelRight;
		double far = rightward ? panelRight : -panelLeft;
		double requestedTravel = Math.abs(requestedDx);
		double availableTravel = Double.POSITIVE_INFINITY;
		if (viewport != null) {
			double screenLeft = -viewport.centerX() - viewport.viewX();
			double screenRight = viewport.width() - 1.0 - viewport.centerX() - viewport.viewX();
			double screenNear = rightward ? screenLeft : -screenRight;
			double screenFar = rightward ? screenRight : -screenLeft;
			near = Math.clamp(near, screenNear, screenFar);
			far = Math.clamp(far, screenNear, screenFar);
			availableTravel = screenFar - before;
		}

		double previous = horizontalProgress;
		double progress = direction * previous;
		if (after < near) {
			// Still on the opposite side: the screen edge ahead cannot have clipped this sample.
			progress = Math.min(0, progress + requestedTravel);
		} else {
			double exterior;
			if (requestedTravel > availableTravel && pointerSensitivity != 1.0) {
				// Spend raw input across the whole visible segment before extrapolating.
				double unspentRaw = Math.max(0, Math.abs(rawDx) - availableTravel / pointerSensitivity);
				exterior = Math.max(0, after - Math.max(far, before)) + unspentRaw;
			} else {
				// Use the request, not subtraction of rounded pointer positions. At 1x
				// the visible and raw portions add up to that same request even if clipped.
				exterior = Math.max(0, requestedTravel - Math.max(0, far - before));
			}
			progress = exterior > 0 ? Math.min(stroke, Math.max(0, progress) + exterior) : 0;
		}
		horizontalProgress = progress == 0 ? 0 : direction * progress;
		if (horizontalProgress == previous) return Action.NONE;
		if (horizontalProgress * backSign >= stroke) return backHoverEnabled ? Action.NONE : Action.BACK;
		if (horizontalProgress * -backSign >= stroke) return Action.FORWARD;
		return Action.NONE;
	}

	/** Signed-net raw GUI travel unlocks Y; only the excess over the lock is admitted. */
	public double verticalDelta(double dy) {
		if (!Double.isFinite(dy)) return 0;
		if (sideIntent()) {
			if (isBackHoverFocused()) wheelUnlockTravel = 0;
			return 0;
		}
		if (!wheelLocked) return dy;
		double net = wheelUnlockTravel + dy;
		if (Math.abs(net) < WHEEL_UNLOCK) {
			wheelUnlockTravel = net;
			return 0;
		}
		wheelLocked = false;
		wheelUnlockTravel = 0;
		return net - Math.copySign(WHEEL_UNLOCK, net);
	}

	/** Physical Y selection never snaps the pointer back to its row representative. */
	public void selectAt(double pointerY, SpatialController.Viewport viewport) {
		if (viewport == null || list.size() == 0 || viewport.height() <= 1) return;
		double screenY = pointerY + viewport.centerY() + viewport.viewY();
		double fraction = Math.clamp(screenY / (viewport.height() - 1.0), 0, 1);
		list.select((int) Math.round(fraction * (list.size() - 1.0)));
	}

	/** System alignment: first/last representatives are the inclusive screen endpoints. */
	public double selectedY(SpatialController.Viewport viewport) {
		double fraction = list.size() <= 1 ? 0 : Math.max(0, list.selectedIndex()) / (list.size() - 1.0);
		return fraction * (viewport.height() - 1.0) - viewport.centerY() - viewport.viewY();
	}

	/** Whole row steps synchronize Y at the caller; signed fractional wheel input survives. */
	public boolean wheelRows(double rows) {
		if (!Double.isFinite(rows) || isBackHoverFocused()) return false;
		if (rows != 0) list.markScrolled();
		double travel = wheelRemainder + rows;
		int steps = (int) travel;
		wheelRemainder = Double.isFinite(travel) ? travel % 1.0 : 0;
		if (steps == 0) return false;
		wheelLocked = true;
		wheelUnlockTravel = 0;
		list.glide(steps);
		return true;
	}

	public boolean sideIntent() { return Math.abs(horizontalProgress) > deadzone; }
	public boolean isBackSideFocused() { return horizontalProgress * backSign > deadzone; }
	public boolean isBackHoverFocused() { return backHoverEnabled && isBackSideFocused(); }
	public double horizontalTravel() { return horizontalProgress; }
}

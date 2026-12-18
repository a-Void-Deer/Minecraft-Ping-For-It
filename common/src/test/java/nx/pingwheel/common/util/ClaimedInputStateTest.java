package nx.pingwheel.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaimedInputStateTest {

	@Test
	void unrelatedAndPressTransitionsDoNotReleaseClaim() {
		ClaimedInputState<String> state = new ClaimedInputState<>();
		state.arm("old");

		assertFalse(state.observe("other", false));
		assertFalse(state.observe("old", true));
		assertTrue(state.isArmed());
	}

	@Test
	void releaseUsesTheRawKeyCapturedBeforeRebinding() {
		ClaimedInputState<String> state = new ClaimedInputState<>();
		state.arm("old");

		assertFalse(state.observe("new", false));
		assertTrue(state.observe("old", false));
		assertFalse(state.isArmed());
	}

	@Test
	void resetDisarmsWithoutEmittingARelease() {
		ClaimedInputState<String> state = new ClaimedInputState<>();
		state.arm("old");
		state.reset();

		assertFalse(state.observe("old", false));
		assertFalse(state.isArmed());
	}

	@Test
	void interruptedKeyDoesNotBlockARebindingAndLifecycleResetDropsTheFence() {
		var state = new ClaimedInputState<String>();
		assertTrue(state.tryArm("old"));
		state.interrupt();
		assertFalse(state.tryArm("old"));
		assertTrue(state.tryArm("new"));
		assertFalse(state.observe("old", false));
		assertTrue(state.observe("new", false));
		assertTrue(state.tryArm("new"));
		state.interrupt();
		state.reset();
		assertTrue(state.tryArm("new"));
	}
}

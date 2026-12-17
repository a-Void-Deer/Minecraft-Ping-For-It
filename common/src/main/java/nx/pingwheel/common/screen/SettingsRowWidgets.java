package nx.pingwheel.common.screen;

import net.minecraft.client.gui.components.AbstractWidget;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** Native-widget geometry only: never reads or changes an option value. */
@NotNullByDefault
final class SettingsRowWidgets {
	private SettingsRowWidgets() {
	}

	/** One physical or declared row; a single widget may occupy only the left half. */
	@NotNullByDefault
	record Row(@Unmodifiable List<AbstractWidget> widgets, boolean leftHalfOnly) {
		Row {
			widgets = List.copyOf(widgets);
			if (widgets.isEmpty() || widgets.size() > 2) throw new IllegalArgumentException("not a settings row");
			if (widgets.size() == 2 && leftHalfOnly) {
				throw new IllegalArgumentException("a pair occupies both halves");
			}
		}

		static Row full(AbstractWidget widget) {
			return new Row(List.of(widget), false);
		}

		static Row half(AbstractWidget widget) {
			return new Row(List.of(widget), true);
		}

		static Row pair(AbstractWidget left, AbstractWidget right) {
			return new Row(List.of(left, right), false);
		}
	}

	static boolean fitsPair(SettingsScreenLayout.Content content, AbstractWidget left, AbstractWidget right,
		ToIntFunction<AbstractWidget> measure) {
		return content.fitsPair(measure.applyAsInt(left), measure.applyAsInt(right));
	}

	static boolean fitsHalf(SettingsScreenLayout.Content content, AbstractWidget widget,
		ToIntFunction<AbstractWidget> measure) {
		return content.fitsHalfRow(measure.applyAsInt(widget));
	}

	/** Expands declared rows without losing their membership or rebuilding their native widgets. */
	static @Unmodifiable List<Row> layoutRows(SettingsScreenLayout.Content content,
		List<Row> declaredRows, ToIntFunction<AbstractWidget> measure) {
		var rows = new ArrayList<Row>();
		for (Row row : declaredRows) {
			var widgets = row.widgets();
			if (widgets.size() == 2 && !fitsPair(content, widgets.getFirst(), widgets.getLast(), measure)) {
				rows.add(Row.full(widgets.getFirst()));
				rows.add(Row.full(widgets.getLast()));
			} else if (widgets.size() == 1 && row.leftHalfOnly()
				&& !fitsHalf(content, widgets.getFirst(), measure)) {
				rows.add(Row.full(widgets.getFirst()));
			} else {
				rows.add(row);
			}
		}
		return List.copyOf(rows);
	}

	static void position(SettingsScreenLayout.Content content, int top, Row row) {
		var widgets = row.widgets();
		int width = widgets.size() == 2 || row.leftHalfOnly() ? content.halfWidth() : content.width();
		for (int index = 0; index < widgets.size(); index++) {
			AbstractWidget widget = widgets.get(index);
			widget.setWidth(width);
			widget.setPosition(content.left() + index * (width + SettingsScreenLayout.COLUMN_GAP), top);
			widget.visible = width > 0;
		}
	}

	/** Convenience for ordinary full-width singletons and pairs whose layout is already decided. */
	static void position(SettingsScreenLayout.Content content, int top, @Unmodifiable List<? extends AbstractWidget> widgets) {
		if (widgets.isEmpty() || widgets.size() > 2) throw new IllegalArgumentException("not a settings row");
		position(content, top, widgets.size() == 2
			? Row.pair(widgets.getFirst(), widgets.getLast())
			: Row.full(widgets.getFirst()));
	}
}

package fun.qu_an.minecraft.asyncparticles.client.compat.performant;

import java.util.ArrayList;
import java.util.List;

public final class PerformantCompat {
	// Performant casts the result of find() to ArrayList in EntitySection.
	@SuppressWarnings("unchecked")
	public static <T> ArrayList<T> find(List<?> instances, Class<?> baseClass, Class<T> type) {
		if (type == baseClass && instances instanceof ArrayList<?> list) {
			return (ArrayList<T>) list;
		}

		ArrayList<T> matches = new ArrayList<>();
		for (Object instance : instances) {
			if (type.isInstance(instance)) {
				matches.add(type.cast(instance));
			}
		}
		return matches;
	}
}

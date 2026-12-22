package fun.qu_an.minecraft.asyncparticles.client.compat.cosycritters;

import pigcart.cosycritters.CosyCritters;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

public class CosyCrittersCompat {
	public static final VarHandle MOTHS;
	public static final VarHandle SPIDERS;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			MOTHS = lookup.findStaticVarHandle(CosyCritters.class, "moths", int.class);
			SPIDERS = lookup.findStaticVarHandle(CosyCritters.class, "spiders", int.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}
}

package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional.neoforge;

import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.CheckedSingleWriterInt2ObjectMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.entity.PartEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientLevel.class, priority = 1500)
public class MixinClientLevel_SafeEntityAccess_On {
	@Final
	@Mutable
	@Shadow(remap = false)
	private Int2ObjectMap<PartEntity<?>> partEntities;

	@Inject(method = "<init>", at = @At(value = "FIELD", remap = false, opcode = Opcodes.PUTFIELD,
		target = "Lnet/minecraft/client/multiplayer/ClientLevel;partEntities:Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;",
		shift = At.Shift.AFTER))
	private void onInitPartEntities(CallbackInfo ci) {
		partEntities = new CheckedSingleWriterInt2ObjectMap<>(ThreadUtil::isOnMainThread, () -> {
			if (ThreadUtil.isOnParticleThread()) {
				Diagnostic.onWorkerEntityLifecycle();
			}
		}, partEntities);
	}
}

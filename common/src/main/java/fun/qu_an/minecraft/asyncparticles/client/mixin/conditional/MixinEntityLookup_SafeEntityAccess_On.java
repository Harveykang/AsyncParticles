package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import org.spongepowered.asm.mixin.Mixin;

import java.util.UUID;

@Mixin(EntityLookup.class)
public class MixinEntityLookup_SafeEntityAccess_On<T extends EntityAccess> {
	@WrapMethod(method = "getEntity(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;")
	private T onGetEntity(UUID uuid, Operation<T> original) {
		return uuid == null && ThreadUtil.isOnClientTickThread() ? null : original.call(uuid);
	}
}

package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional.neoforge;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.EntityStorageHelper;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Collection;
import java.util.Collections;

@Mixin(ClientLevel.class)
public class MixinClientLevel_SafeEntityAccess_Off {
	@WrapMethod(method = "getPartEntities", remap = false)
	private Collection<PartEntity<?>> onGetPartEntities(Operation<Collection<PartEntity<?>>> original) {
		return EntityStorageHelper.isReadBlocked() ? Collections.emptyList() : original.call();
	}
}

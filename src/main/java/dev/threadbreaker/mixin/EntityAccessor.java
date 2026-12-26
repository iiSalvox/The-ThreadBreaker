package dev.threadbreaker.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** En 26.3 invulnerableTime es privado en Entity. */
@Mixin(Entity.class)
public interface EntityAccessor {
    @Accessor("invulnerableTime")
    int tb$getInvulnerableTime();

    @Accessor("invulnerableTime")
    void tb$setInvulnerableTime(int ticks);
}

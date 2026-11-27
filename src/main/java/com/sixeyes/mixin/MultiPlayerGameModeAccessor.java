package com.sixeyes.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MultiPlayerGameMode.class)
public interface MultiPlayerGameModeAccessor {
    @Accessor("carriedIndex")
    int getCarriedIndex();

    @Accessor("carriedIndex")
    void setCarriedIndex(int carriedIndex);

    @Invoker("ensureHasSentCarriedItem")
    void invokeEnsureHasSentCarriedItem();
}

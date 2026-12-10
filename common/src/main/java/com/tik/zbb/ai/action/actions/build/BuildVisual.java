package com.tik.zbb.ai.action.actions.build;

import com.tik.zbb.config.ConfigManager;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import org.greenrobot.eventbus.Subscribe;

public class BuildVisual
{
    @Subscribe
    public void onAnyBlockPlaced(BuildAction.OnAnyBlockPlacedEvent event)
    {
        boolean buildBlockSound = ConfigManager.getConfigSnapshot().game().visualEffects().buildBlockSound();
        BlockSoundSet sounds = event.placedState().getSounds(event.level());

        if (buildBlockSound)
            sounds.placeSound().ifPresent(placeSound ->
                    event.level().playSound(null, event.pos(), placeSound, SoundSource.BLOCKS, sounds.volume(), sounds.pitch())
            );
    }
}

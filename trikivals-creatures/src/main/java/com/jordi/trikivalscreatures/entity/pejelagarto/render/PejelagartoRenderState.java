package com.jordi.trikivalscreatures.entity.pejelagarto.render;

import com.jordi.trikivalscreatures.entity.core.client.AnimatedRenderState;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoVariant;
import com.jordi.trikivalscreatures.entity.pejelagarto.anims.PejelagartoAnimation;

public class PejelagartoRenderState extends AnimatedRenderState<PejelagartoAnimation> {
    public PejelagartoVariant variant;

    public boolean inWater;
}

package com.sixeyes.client.ai;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.training.loss.Loss;

/**
 * Motion L2 with hard-state weighting + click BCE + hitbox-intent L2.
 */
public final class NeuroLoss extends Loss {

    public NeuroLoss() {
        super("NeuroLoss");
    }

    @Override
    public NDArray evaluate(NDList labels, NDList predictions) {
        NDArray target = labels.singletonOrThrow();
        NDArray predicted = predictions.singletonOrThrow();

        NDArray click = target.get(":,2");
        NDArray clickMask = click.reshape(-1, 1);

        NDArray motionTarget = target.get(":,0:2");
        NDArray perRowMotion = predicted.get(":,0:2")
                .sub(motionTarget)
                .square()
                .mean(new int[]{1}, true);
        NDArray magnitude = motionTarget.abs().mean(new int[]{1}, true);
        NDArray weight = clickMask.mul(2f)
                .add(1f)
                .add(magnitude.mul(0.1f))
                .minimum(4f);
        NDArray motion = perRowMotion.mul(weight).sum().div(weight.sum());

        NDArray clickLogit = predicted.get(":,2");
        NDArray bce = clickLogit.maximum(0f)
                .sub(clickLogit.mul(click))
                .add(clickLogit.abs().neg().exp().add(1f).log())
                .mean();

        NDArray intent = predicted.get(":,3:5")
                .sub(target.get(":,3:5"))
                .square()
                .mean(new int[]{1}, true);
        NDArray intentLoss = intent.mul(clickMask).sum().div(clickMask.sum().add(1.0e-6f));

        return motion.add(bce.mul(0.5f)).add(intentLoss.mul(0.5f));
    }
}

package com.sixeyes.client.ai;

import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.types.DataType;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.AbstractBlock;
import ai.djl.nn.Activation;
import ai.djl.nn.core.Linear;
import ai.djl.nn.recurrent.GRU;
import ai.djl.training.ParameterStore;
import ai.djl.util.PairList;

/**
 * GRU over a window of feature rows, followed by per-tick heads.
 *
 * <p>Output layout per tick: {@code [dyaw, dpitch, clickLogit, intentU, intentV]}.
 */
public final class NeuroGruBlock extends AbstractBlock {
    public static final int SEQUENCE = 16;
    public static final int HIDDEN = 96;
    public static final int MLP = 64;
    public static final int OUT = 5;

    private final GRU gru;
    private final Linear first;
    private final Linear second;

    public NeuroGruBlock() {
        super((byte) 1);
        this.gru = GRU.builder()
                .setStateSize(HIDDEN)
                .setNumLayers(1)
                .optBatchFirst(true)
                .optReturnState(false)
                .optDropRate(0.1f)
                .build();
        this.first = Linear.builder().setUnits(MLP).build();
        this.second = Linear.builder().setUnits(OUT).build();

        addChildBlock("gru", gru);
        addChildBlock("first", first);
        addChildBlock("second", second);
    }

    @Override
    protected NDList forwardInternal(
            ParameterStore parameterStore,
            NDList inputs,
            boolean training,
            PairList<String, Object> params
    ) {
        NDArray input = inputs.head();
        NDArray sequence = gru.forward(parameterStore, new NDList(input), training).singletonOrThrow();
        Shape shape = sequence.getShape();
        long batch = shape.get(0);
        long time = shape.get(1);

        NDArray flat = sequence.reshape(batch * time, HIDDEN);
        NDArray hidden = first.forward(parameterStore, new NDList(flat), training).singletonOrThrow();
        NDArray output = second.forward(parameterStore, new NDList(Activation.relu(hidden)), training)
                .singletonOrThrow();
        return new NDList(output);
    }

    @Override
    protected void initializeChildBlocks(NDManager manager, DataType dataType, Shape... inputShapes) {
        Shape input = inputShapes[0];
        gru.initialize(manager, dataType, input);

        Shape[] gruOutputs = gru.getOutputShapes(new Shape[]{input});
        Shape sequenceShape = gruOutputs[0];
        Shape flatShape = new Shape(sequenceShape.get(0) * sequenceShape.get(1), HIDDEN);

        first.initialize(manager, dataType, flatShape);
        Shape[] firstOutputs = first.getOutputShapes(new Shape[]{flatShape});
        second.initialize(manager, dataType, firstOutputs[0]);
    }

    @Override
    public Shape[] getOutputShapes(Shape[] inputs) {
        Shape input = inputs[0];
        return new Shape[]{new Shape(input.get(0) * input.get(1), OUT)};
    }
}

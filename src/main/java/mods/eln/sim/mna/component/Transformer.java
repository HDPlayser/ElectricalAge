package mods.eln.sim.mna.component;

import mods.eln.sim.mna.SubSystem;
import mods.eln.sim.mna.state.CurrentState;
import mods.eln.sim.mna.state.State;

public class Transformer extends Bipole {

    public Transformer() {}

    public CurrentState aCurrentState = new CurrentState();
    public CurrentState bCurrentState = new CurrentState();

    public Transformer(State aPin, State bPin) {
        super(aPin, bPin);
    }

    double ratio = 1;

    public void setRatio(double ratio) {
        if (!Double.isFinite(ratio) || ratio <= 0.0) throw new IllegalArgumentException("Invalid transformer ratio");
        if (this.ratio == ratio) return;
        this.ratio = ratio;
        dirty();
    }

    public double getRatio() {
        return ratio;
    }

    @Override
    public void quitSubSystem() {
        SubSystem localSubSystem = getLocalSubSystem();
        if (localSubSystem != null) {
            localSubSystem.states.remove(aCurrentState);
            localSubSystem.states.remove(bCurrentState);
        }
        super.quitSubSystem();
    }

    @Override
    public void addToSubsystem(SubSystem s) {
        super.addToSubsystem(s);
        s.addState(aCurrentState);
        s.addState(bCurrentState);
    }

    @Override
    public void applyToSubsystem(SubSystem s) {
        // The two winding equations jointly enforce Vb = ratio * Va and
        // Ia + ratio * Ib = 0, including when power flows from B to A.
        s.addToA(bPin, bCurrentState, 1.0);
        s.addToA(bCurrentState, bPin, 1.0);
        s.addToA(bCurrentState, aPin, -ratio);

        s.addToA(aPin, aCurrentState, 1.0);
        s.addToA(aCurrentState, aPin, 1.0);
        s.addToA(aCurrentState, bPin, -1 / ratio);

        s.addToA(aCurrentState, aCurrentState, 1.0);
        s.addToA(aCurrentState, bCurrentState, ratio);
        s.addToA(bCurrentState, aCurrentState, 1.0);
        s.addToA(bCurrentState, bCurrentState, ratio);
    }

    @Override
    public double getCurrent() {
        return aCurrentState.state;
    }

    @Override
    public double getCurrentAt(State pin) {
        return pin == aPin ? aCurrentState.state : bCurrentState.state;
    }
}

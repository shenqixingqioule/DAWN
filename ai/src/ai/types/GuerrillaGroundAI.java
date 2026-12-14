/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  arc.math.Mathf
 *  arc.math.geom.Position
 *  arc.math.geom.Vec2
 *  arc.struct.IntSeq
 *  arc.struct.ObjectMap
 *  arc.struct.ObjectMap$Entry
 *  arc.util.Log
 *  mindustry.ai.types.GroundAI
 *  mindustry.content.Blocks
 *  mindustry.entities.Units
 *  mindustry.game.Team
 *  mindustry.gen.Building
 *  mindustry.gen.Teamc
 *  mindustry.gen.Unit
 *  mindustry.type.UnitType
 *  mindustry.world.blocks.defense.turrets.Turret
 */
package ai.types;

import arc.math.Mathf;
import arc.math.geom.Position;
import arc.math.geom.Vec2;
import arc.struct.IntSeq;
import arc.struct.ObjectMap;
import arc.util.Log;
import mindustry.ai.types.GroundAI;
import mindustry.content.Blocks;
import mindustry.entities.Units;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Teamc;
import mindustry.gen.Unit;
import mindustry.type.UnitType;
import mindustry.world.blocks.defense.turrets.Turret;

public class GuerrillaGroundAI
extends GroundAI {
    public static float unitSearchMult = 1.5f;
    public static float retreatSelfDefMult = 0.5f;
    public static float defaultBuildingSafeDist = 60.0f;
    public static float scoreHpWeight = 60.0f;
    public static float scoreDistWeight = 40.0f;
    public static int retargetInterval = 10;
    public static int stateCleanupInterval = 300;
    public static ObjectMap<Integer, State> states = new ObjectMap<>();
    public static int tickCounter = 0;

    private State getState(Unit unit) {
        State state = states.get(unit.id);
        if (state == null || state.unit != unit) {
            state = new State();
            state.unit = unit;
            states.put(unit.id, state);
        }
        return state;
    }

    public static void reset() {
        states.clear();
        tickCounter = 0;
    }

    private static void cleanupStates() {
        IntSeq intSeq = new IntSeq();
        for (ObjectMap.Entry<Integer, State> entry : states.entries()) {
            State state = entry.value;
            if (state.unit != null && state.unit.isValid()) continue;
            intSeq.add(entry.key.intValue());
        }
        for (int i = 0; i < intSeq.size; ++i) {
            states.remove(intSeq.get(i));
        }
    }

    private void autoConfig(Unit unit, State state) {
        if (state.configured) {
            return;
        }
        state.configured = true;
        UnitType unitType = unit.type;
        float f = unitType.maxRange > 0.0f ? unitType.maxRange : 80.0f;
        float f2 = unitType.speed;
        float f3 = unitType.health;
        float f4 = unitType.hitSize;
        state.hpThreshold = Mathf.clamp((float)(0.45f - f3 / 6000.0f), (float)0.15f, (float)0.45f);
        state.combatKeepDist = Math.max(20.0f, f * 0.3f);
        state.hysteresis = Math.max(10.0f, f * 0.15f + f2 * 3.0f);
        state.turretSafetyFactor = Mathf.clamp((float)(1.5f - f2 / 25.0f - f4 / 200.0f), (float)1.05f, (float)1.5f);
        state.ownRangeFactor = Mathf.clamp((float)(0.95f - f4 / 300.0f), (float)0.75f, (float)0.95f);
        state.buildingSearchMult = Math.max(8.0f, f / 6.0f);
        state.repairSearchMult = Math.max(10.0f, f / 5.0f);
        state.repairArriveDist = Math.max(8.0f, f4 * 1.5f);
        state.attackBuildings = f >= 120.0f;
    }

    private float safeRange(Unit unit) {
        float f = unit.range();
        return f > 0.0f ? f : 80.0f;
    }

    private float unitSearchRange(Unit unit) {
        return this.safeRange(unit) * unitSearchMult;
    }

    private float buildingSearchRange(Unit unit, State state) {
        return this.safeRange(unit) * state.buildingSearchMult;
    }

    private float repairSearchRange(Unit unit, State state) {
        return this.safeRange(unit) * state.repairSearchMult;
    }

    private float retreatSelfDefRange(Unit unit) {
        return this.safeRange(unit) * retreatSelfDefMult;
    }

    private float desiredDistanceTo(Unit unit, Building building, State state) {
        float f = this.safeRange(unit) * state.ownRangeFactor;
        float f2 = building.block instanceof Turret ? ((Turret)building.block).range * state.turretSafetyFactor : defaultBuildingSafeDist;
        return Math.min(f2, f);
    }

    private boolean validTarget(Teamc teamc) {
        return teamc instanceof Unit && ((Unit)teamc).isValid() || teamc instanceof Building && ((Building)teamc).isValid();
    }

    private Unit findBestEnemyUnit(Unit unit, float f) {
        Unit[] unitArray = new Unit[]{null};
        float[] fArray = new float[]{-3.4028235E38f};
        Units.nearbyEnemies((Team)unit.team, (float)unit.x, (float)unit.y, (float)f, unit2 -> {
            float f2;
            if (!unit2.isValid()) {
                return;
            }
            float f3 = unit.dst((Position)unit2);
            if (f3 > f) {
                return;
            }
            float f4 = unit2.maxHealth > 0.0f ? unit2.health / unit2.maxHealth : 1.0f;
            float f5 = (1.0f - f4) * scoreHpWeight + (f2 = 1.0f - f3 / f) * scoreDistWeight;
            if (f5 > fArray[0]) {
                fArray[0] = f5;
                unitArray[0] = unit2;
            }
        });
        return unitArray[0];
    }

    private Building findBestEnemyBuilding(Unit unit, float f) {
        Building[] buildingArray = new Building[]{null};
        float[] fArray = new float[]{-3.4028235E38f};
        Units.nearbyBuildings((float)unit.x, (float)unit.y, (float)f, building -> {
            float f2;
            if (!building.isValid()) {
                return;
            }
            if (building.team == unit.team) {
                return;
            }
            if (building.team == Team.derelict) {
                return;
            }
            float f3 = unit.dst((Position)building);
            if (f3 > f) {
                return;
            }
            float f4 = building.maxHealth > 0.0f ? building.health / building.maxHealth : 1.0f;
            float f5 = (1.0f - f4) * scoreHpWeight + (f2 = 1.0f - f3 / f) * scoreDistWeight;
            if (f5 > fArray[0]) {
                fArray[0] = f5;
                buildingArray[0] = building;
            }
        });
        return buildingArray[0];
    }

    private void validateLocks(Unit unit, State state) {
        if (state.lockedUnit != null && (!state.lockedUnit.isValid() || unit.dst((Position)state.lockedUnit) > this.unitSearchRange(unit))) {
            state.lockedUnit = null;
        }
        if (state.lockedBuilding != null && (!state.lockedBuilding.isValid() || unit.dst((Position)state.lockedBuilding) > this.buildingSearchRange(unit, state))) {
            state.lockedBuilding = null;
        }
        if (state.repairTarget != null && !state.repairTarget.isValid()) {
            state.repairTarget = null;
        }
    }

    private void updateTargeting(Unit unit) {
        Building building2;
        float f;
        State state = this.getState(unit);
        this.validateLocks(unit, state);
        if (state.targetTimer < retargetInterval) {
            ++state.targetTimer;
            return;
        }
        state.targetTimer = 0;
        float f2 = f = unit.maxHealth > 0.0f ? unit.health / unit.maxHealth : 1.0f;
        if (f < state.hpThreshold) {
            if (state.repairTarget == null) {
                state.repairTarget = Units.closestBuilding((Team)unit.team, (float)unit.x, (float)unit.y, (float)this.repairSearchRange(unit, state), building -> building.isValid() && building.block == Blocks.repairTurret && building.team == unit.team);
            }
            state.lockedBuilding = null;
            Teamc teamc = this.target;
            this.target = state.lockedUnit != null && state.lockedUnit.isValid() ? state.lockedUnit : (teamc instanceof Unit && ((Unit)teamc).isValid() && unit.within((Position)((Unit)teamc), this.retreatSelfDefRange(unit)) ? teamc : this.findBestEnemyUnit(unit, this.retreatSelfDefRange(unit)));
            return;
        }
        state.repairTarget = null;
        if (state.lockedUnit != null && state.lockedUnit.isValid()) {
            this.target = state.lockedUnit;
            return;
        }
        if (state.lockedBuilding != null && state.lockedBuilding.isValid()) {
            this.target = state.lockedBuilding;
            return;
        }
        Unit unit2 = this.findBestEnemyUnit(unit, this.unitSearchRange(unit));
        if (unit2 != null) {
            state.lockedUnit = unit2;
            this.target = unit2;
            return;
        }
        if (state.attackBuildings && (building2 = this.findBestEnemyBuilding(unit, this.buildingSearchRange(unit, state))) != null) {
            state.lockedBuilding = building2;
            this.target = building2;
            return;
        }
        this.target = null;
    }

    private Vec2 findRetreatPoint(Unit unit, State state) {
        Building building2 = Units.closestBuilding((Team)unit.team, (float)unit.x, (float)unit.y, (float)1000.0f, building -> building.isValid() && building.team == unit.team && building.block != null);
        if (building2 != null) {
            state.tmpVec.set(building2.x, building2.y);
            return state.tmpVec;
        }
        Unit[] unitArray = new Unit[]{null};
        float[] fArray = new float[]{Float.MAX_VALUE};
        Units.nearbyEnemies((Team)unit.team, (float)unit.x, (float)unit.y, (float)600.0f, unit2 -> {
            if (!unit2.isValid()) {
                return;
            }
            float f = unit.dst((Position)unit2);
            if (f < fArray[0]) {
                fArray[0] = f;
                unitArray[0] = unit2;
            }
        });
        if (unitArray[0] != null) {
            float f = unitArray[0].angleTo((Position)unit);
            state.tmpVec.trns(f, 200.0f).add(unit.x, unit.y);
        } else {
            state.tmpVec.set(unit.x, unit.y);
        }
        return state.tmpVec;
    }

    private void updateMovement(Unit unit) {
        State state = this.getState(unit);
        float f = unit.maxHealth > 0.0f ? unit.health / unit.maxHealth : 1.0f;
        Teamc teamc = this.target;
        if (f < state.hpThreshold) {
            if (teamc != null && teamc instanceof Unit && ((Unit)teamc).isValid()) {
                unit.lookAt(teamc.x(), teamc.y());
            } else if (state.repairTarget != null && state.repairTarget.isValid()) {
                unit.lookAt(state.repairTarget.x, state.repairTarget.y);
            }
            if (state.repairTarget != null && state.repairTarget.isValid()) {
                state.tmpVec.set(state.repairTarget.x, state.repairTarget.y);
                unit.approach(state.tmpVec);
                if (unit.within((Position)state.repairTarget, state.repairArriveDist)) {
                    unit.vel.setZero();
                }
            } else {
                Vec2 vec2 = this.findRetreatPoint(unit, state);
                if (unit.within(vec2.x, vec2.y, 20.0f)) {
                    unit.vel.setZero();
                } else {
                    unit.approach(vec2);
                }
            }
            return;
        }
        if (teamc == null || !this.validTarget(teamc)) {
            unit.vel.setZero();
            return;
        }
        if (teamc instanceof Unit) {
            Unit unit2 = (Unit)teamc;
            float f2 = Math.max(state.combatKeepDist, this.safeRange(unit) * 0.4f);
            float f3 = unit.dst((Position)unit2);
            float f4 = unit2.angleTo((Position)unit);
            if (f3 < f2 - state.hysteresis) {
                state.tmpVec.trns(f4, f2).add(unit2.x, unit2.y);
                unit.approach(state.tmpVec);
            } else if (f3 > f2 + state.hysteresis) {
                state.tmpVec.set(unit2.x, unit2.y);
                unit.approach(state.tmpVec);
            } else {
                unit.vel.setZero();
            }
            unit.lookAt(unit2.x, unit2.y);
            return;
        }
        if (teamc instanceof Building) {
            Building building = (Building)teamc;
            float f5 = this.desiredDistanceTo(unit, building, state);
            float f6 = unit.dst((Position)building);
            float f7 = building.angleTo((Position)unit);
            if (f6 < f5 - state.hysteresis) {
                state.tmpVec.trns(f7, f5).add(building.x, building.y);
                unit.approach(state.tmpVec);
            } else if (f6 > f5 + state.hysteresis) {
                state.tmpVec.set(building.x, building.y);
                unit.approach(state.tmpVec);
            } else {
                unit.vel.setZero();
            }
            unit.lookAt(building.x, building.y);
            return;
        }
        unit.vel.setZero();
    }

    private boolean shouldShoot(Unit unit) {
        State state = this.getState(unit);
        float f = unit.maxHealth > 0.0f ? unit.health / unit.maxHealth : 1.0f;
        Teamc teamc = this.target;
        if (teamc == null || !this.validTarget(teamc)) {
            return false;
        }
        if (f < state.hpThreshold) {
            if (teamc instanceof Unit) {
                return unit.within((Position)((Unit)teamc), this.retreatSelfDefRange(unit));
            }
            return false;
        }
        float f2 = unit.range();
        if (teamc instanceof Unit) {
            return unit.within((Position)((Unit)teamc), f2);
        }
        if (teamc instanceof Building) {
            return unit.within((Position)((Building)teamc), f2);
        }
        return false;
    }

    public void updateUnit() {
        try {
            Unit unit = this.unit;
            if (unit == null || !unit.isValid()) {
                return;
            }
            State state = this.getState(unit);
            this.autoConfig(unit, state);
            this.updateTargeting(unit);
            this.updateMovement(unit);
            boolean bl = this.shouldShoot(unit);
            unit.controlWeapons(bl, bl);
            if (++tickCounter % stateCleanupInterval == 0) {
                GuerrillaGroundAI.cleanupStates();
            }
        }
        catch (Exception exception) {
            Log.err((String)("[GuerrillaGroundAI] updateUnit: " + String.valueOf(exception)), (Object[])new Object[0]);
        }
    }

    public static class State {
        public Unit unit;
        public float hpThreshold = 0.333f;
        public float hysteresis = 20.0f;
        public float combatKeepDist = 40.0f;
        public float turretSafetyFactor = 1.25f;
        public float ownRangeFactor = 0.9f;
        public float buildingSearchMult = 10.0f;
        public float repairSearchMult = 12.5f;
        public float repairArriveDist = 10.0f;
        public boolean attackBuildings = true;
        public boolean configured = false;
        public Building repairTarget;
        public Building lockedBuilding;
        public Unit lockedUnit;
        public int targetTimer = retargetInterval;
        public final Vec2 tmpVec = new Vec2();
    }
}


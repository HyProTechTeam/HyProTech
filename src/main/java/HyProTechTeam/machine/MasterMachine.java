package HyProTechTeam.machine;

import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;

import HyProTechTeam.HyProTechComponents;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergySide;

/** Base definition that supplies generic machine energy and progress defaults. */
public abstract class MasterMachine implements MachineDefinition {
    /** Returns the fallback energy capacity. */
    protected int defaultCapacity() {
        return 10000;
    }

    /** Returns the fallback maximum energy transfer. */
    protected int defaultMaxTransfer() {
        return 5000;
    }

    /** Returns the fallback progress threshold. */
    protected int defaultProgressMax() {
        return 100;
    }

    /** Fills missing values and restores all side masks when both masks are empty. */
    @Override
    public void configureDefaults(MachineComponent machine, EnergyNodeComponent energy) {
        if (energy != null) {
            if (energy.getNodeType() != EnergyNodeComponent.NodeType.MACHINE) {
                energy.setNodeType(EnergyNodeComponent.NodeType.MACHINE);
            }
            if (energy.getCapacity() <= 0) {
                energy.setCapacity(defaultCapacity());
            }
            if (energy.getMaxTransfer() <= 0) {
                energy.setMaxTransfer(defaultMaxTransfer());
            }
            // An entirely empty pair of masks is replaced with the default open sides.
            if (energy.getInputMask() == 0 && energy.getOutputMask() == 0) {
                energy.setInputMask(EnergySide.ALL_MASK);
                energy.setOutputMask(EnergySide.ALL_MASK);
            }
        }
        if (machine != null && machine.getProgressMax() <= 0) {
            machine.setProgressMax(defaultProgressMax());
        }
    }

    public int resolvePrototypeConsumption(BlockType blockType) {
        if (blockType == null) {
            return 0;
        }
        Holder<ChunkStore> protoHolder = blockType.getBlockEntity();
        if (protoHolder == null) {
            return 0;
        }
        EnergyNodeComponent protoEnergy = protoHolder.getComponent(HyProTechComponents.ENERGY);
        return protoEnergy == null ? 0 : Math.max(0, protoEnergy.getConsumption());
    }

    protected int getProtoTier(BlockType blockType, ComponentType<ChunkStore, ? extends MachineComponent> componentType) {
        int ret = -1;
        if (blockType != null && componentType != null) {
            Holder<ChunkStore> proto = blockType.getBlockEntity();
            if (proto != null) {
                MachineComponent mc = proto.getComponent(componentType);
                if ( mc != null ) {
                    ret = mc.getTier();
                }
            }
        }
        return ret;
    }
}

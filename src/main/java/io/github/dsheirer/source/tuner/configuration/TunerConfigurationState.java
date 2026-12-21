/*
 * *****************************************************************************
 * Copyright (C) 2014-2022 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */

package io.github.dsheirer.source.tuner.configuration;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.TunerType;

import java.util.ArrayList;
import java.util.List;

/**
 * Persistable instance of tuner configurations and disabled tuners
 */
@JsonSerialize
public class TunerConfigurationState
{
    private List<DisabledTuner> mDisabledTuners = new ArrayList();
    private List<TunerConfiguration> mTunerConfigurations = new ArrayList<>();
    private List<TunerConfiguration> mImportedConfigurations = new ArrayList<>();

    public TunerConfigurationState()
    {
    }

    /**
     * List of currently disabled tuners
     */
    public List<DisabledTuner> getDisabledTuners()
    {
        return mDisabledTuners;
    }

    /**
     * Sets the list of disabled tuners
     */
    public void setDisabledTuners(List<DisabledTuner> disabledTuners)
    {
        mDisabledTuners = disabledTuners;
    }

    /**
     * Get list of tuner configurations
     */
    public List<TunerConfiguration> getTunerConfigurations()
    {
        return mTunerConfigurations;
    }

    /**
     * Sets the list of tuner configurations
     */
    public void setTunerConfigurations(List<TunerConfiguration> tunerConfigurations)
    {
        mTunerConfigurations = tunerConfigurations;
    }

    /**
     * Get list of tuner configurations that were imported from another computer and are not yet used by a tuner.  A
     * configuration identifies its tuner by the USB bus and port on the other computer, so an imported configuration is
     * used by the first tuner of the same type that starts (see claimImported()).
     */
    public List<TunerConfiguration> getImportedConfigurations()
    {
        return mImportedConfigurations;
    }

    /**
     * Sets the list of imported tuner configurations that are not yet used by a tuner
     */
    public void setImportedConfigurations(List<TunerConfiguration> importedConfigurations)
    {
        mImportedConfigurations = new ArrayList<>(nonNull(importedConfigurations));
    }

    /**
     * Creates a copy of this state (new lists that contain the same configuration instances) without the recording
     * tuner configurations and disabled recording tuners, which refer to recording files on this computer.  Imported
     * configurations that are not yet used by a tuner are included as tuner configurations.
     * @return copy without recording tuners.
     */
    @JsonIgnore
    public TunerConfigurationState copyWithoutRecordingTuners()
    {
        TunerConfigurationState copy = new TunerConfigurationState();

        for(TunerConfiguration configuration: nonNull(mTunerConfigurations))
        {
            if(isTransferable(configuration))
            {
                copy.getTunerConfigurations().add(configuration);
            }
        }

        copy.getTunerConfigurations().addAll(mImportedConfigurations);

        for(DisabledTuner disabledTuner: nonNull(mDisabledTuners))
        {
            if(isTransferable(disabledTuner))
            {
                copy.getDisabledTuners().add(disabledTuner);
            }
        }

        return copy;
    }

    /**
     * Adds the tuner configurations of the imported state to the imported configurations of this state, replacing any
     * earlier imported configurations.  Recording tuner configurations are ignored, since they refer to recording
     * files on the other computer.  Disabled tuners are ignored, since they are identified by the USB bus and port on
     * the other computer, where this computer can have a different tuner.
     *
     * @param imported state from the other computer
     * @return count of the imported configurations
     */
    @JsonIgnore
    public int importConfigurations(TunerConfigurationState imported)
    {
        List<TunerConfiguration> configurations = new ArrayList<>();

        if(imported != null)
        {
            for(TunerConfiguration configuration: nonNull(imported.getTunerConfigurations()))
            {
                if(isTransferable(configuration))
                {
                    configurations.add(configuration);
                }
            }
        }

        if(!configurations.isEmpty())
        {
            mImportedConfigurations = configurations;
        }

        return configurations.size();
    }

    /**
     * Assigns an imported configuration to the tuner, replacing the tuner's current configuration: the imported
     * configuration with the same tuner type and unique ID, or else the first one with the same tuner type.
     * @param tunerType of the tuner
     * @param uniqueID of the tuner on this computer
     * @return true if the tuner now has an imported configuration
     */
    @JsonIgnore
    public boolean claimImported(TunerType tunerType, String uniqueID)
    {
        TunerConfiguration claimed = null;

        for(TunerConfiguration configuration: mImportedConfigurations)
        {
            if(configuration.getTunerType() == tunerType && (claimed == null ||
                configuration.getUniqueID().equalsIgnoreCase(uniqueID)))
            {
                claimed = configuration;
            }
        }

        if(claimed == null)
        {
            return false;
        }

        mImportedConfigurations.remove(claimed);
        claimed.setUniqueID(uniqueID);
        int index = indexOf(tunerType, uniqueID);

        if(index >= 0)
        {
            mTunerConfigurations.set(index, claimed);
        }
        else
        {
            mTunerConfigurations.add(claimed);
        }

        return true;
    }

    /**
     * Index of the configuration that has the tuner type and unique ID (case-insensitive), or -1.
     */
    private int indexOf(TunerType tunerType, String uniqueID)
    {
        for(int x = 0; x < mTunerConfigurations.size(); x++)
        {
            TunerConfiguration existing = mTunerConfigurations.get(x);

            if(existing != null && existing.getTunerType() == tunerType && existing.getUniqueID() != null &&
                existing.getUniqueID().equalsIgnoreCase(uniqueID))
            {
                return x;
            }
        }

        return -1;
    }

    /**
     * Indicates if the configuration can be transferred to another computer: it identifies a (non-recording) tuner.
     */
    private static boolean isTransferable(TunerConfiguration configuration)
    {
        return configuration != null && configuration.getUniqueID() != null &&
            configuration.getTunerType() != null && configuration.getTunerType() != TunerType.RECORDING;
    }

    /**
     * Indicates if the disabled tuner can be transferred to another computer: it identifies a (non-recording) tuner.
     */
    private static boolean isTransferable(DisabledTuner disabledTuner)
    {
        return disabledTuner != null && disabledTuner.tunerClass() != null && disabledTuner.id() != null &&
            disabledTuner.tunerClass() != TunerClass.RECORDING_TUNER;
    }

    /**
     * The list argument or an empty list when the argument is null.
     */
    private static <T> List<T> nonNull(List<T> list)
    {
        return list != null ? list : List.of();
    }
}

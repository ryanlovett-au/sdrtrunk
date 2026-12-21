/*
 * *****************************************************************************
 * Copyright (C) 2026 Ryan Lovett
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
package io.github.dsheirer.configuration.transfer;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.airspy.AirspyTunerConfiguration;
import io.github.dsheirer.source.tuner.configuration.DisabledTuner;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.configuration.TunerConfigurationState;
import io.github.dsheirer.source.tuner.recording.RecordingTunerConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for tuner settings export (snapshot without recording tuners), serialization and import.
 */
public class TunerConfigurationTransferTest
{
    private static AirspyTunerConfiguration airspy(String serial, int sampleRate, double ppm)
    {
        AirspyTunerConfiguration configuration = new AirspyTunerConfiguration(serial);
        configuration.setSampleRate(sampleRate);
        configuration.setFrequencyCorrection(ppm);
        return configuration;
    }

    @Test
    public void exportExcludesRecordingTuners()
    {
        TunerConfigurationState state = new TunerConfigurationState();
        state.getTunerConfigurations().add(airspy("A1", 10_000_000, 1.0));
        RecordingTunerConfiguration recording = new RecordingTunerConfiguration("recording-1");
        recording.setPath("/Users/someone/recording.wav");
        state.getTunerConfigurations().add(recording);
        state.getDisabledTuners().add(new DisabledTuner(TunerClass.AIRSPY, "A2"));
        state.getDisabledTuners().add(new DisabledTuner(TunerClass.RECORDING_TUNER, "recording-2"));

        TunerConfigurationState copy = state.copyWithoutRecordingTuners();

        assertEquals(1, copy.getTunerConfigurations().size());
        assertEquals("A1", copy.getTunerConfigurations().getFirst().getUniqueID());
        assertEquals(List.of(new DisabledTuner(TunerClass.AIRSPY, "A2")), copy.getDisabledTuners());
        assertEquals(2, state.getTunerConfigurations().size(), "Source state is unchanged");
    }

    @Test
    public void serializationRoundTrip() throws Exception
    {
        TunerConfigurationState state = new TunerConfigurationState();
        state.getTunerConfigurations().add(airspy("A1B2", 6_000_000, -2.5));
        state.getDisabledTuners().add(new DisabledTuner(TunerClass.RTL2832, "00000001"));

        //Same mappers as the tuner configuration manager
        byte[] json = new ObjectMapper().writeValueAsBytes(state);
        TunerConfigurationState read = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .readValue(json, TunerConfigurationState.class);

        TunerConfiguration configuration = read.getTunerConfigurations().getFirst();
        AirspyTunerConfiguration airspy = assertInstanceOf(AirspyTunerConfiguration.class, configuration);
        assertEquals("A1B2", airspy.getUniqueID());
        assertEquals(6_000_000, airspy.getSampleRate());
        assertEquals(-2.5, airspy.getFrequencyCorrection());
        assertEquals(TunerType.AIRSPY_R820T, airspy.getTunerType());
        assertEquals(new DisabledTuner(TunerClass.RTL2832, "00000001"), read.getDisabledTuners().getFirst());
    }

    /**
     * State with one imported Airspy configuration, from a USB port that this computer doesn't have.
     */
    private static TunerConfigurationState importAirspy(TunerConfigurationState state)
    {
        TunerConfigurationState imported = new TunerConfigurationState();
        imported.getTunerConfigurations().add(airspy("Airspy USB Bus:33 Port:1", 6_000_000, -0.3));
        imported.getTunerConfigurations().add(new RecordingTunerConfiguration("recording-2"));
        imported.getDisabledTuners().add(new DisabledTuner(TunerClass.RTL2832, "RTL-2832 USB Bus:1 Port:1"));
        assertEquals(1, state.importConfigurations(imported), "Recording tuners are not imported");
        assertTrue(state.getDisabledTuners().isEmpty(), "Disabled tuners refer to ports of the other computer");
        return state;
    }

    @Test
    public void importedConfigurationIsUsedOnAnotherUsbPort() throws Exception
    {
        TunerConfigurationState state = importAirspy(new TunerConfigurationState());

        //The imported configuration waits for a tuner across a restart
        byte[] json = new ObjectMapper().writeValueAsBytes(state);
        state = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .readValue(json, TunerConfigurationState.class);
        assertTrue(state.getTunerConfigurations().isEmpty());

        assertFalse(state.claimImported(TunerType.HACKRF_ONE, "HackRF USB Bus:2 Port:4"), "Another tuner type");
        assertTrue(state.claimImported(TunerType.AIRSPY_R820T, "Airspy USB Bus:2 Port:4"));

        AirspyTunerConfiguration claimed = (AirspyTunerConfiguration)state.getTunerConfigurations().getFirst();
        assertEquals("Airspy USB Bus:2 Port:4", claimed.getUniqueID());
        assertEquals(6_000_000, claimed.getSampleRate());
        assertEquals(-0.3, claimed.getFrequencyCorrection());

        //Used once: a second tuner of the same type has its own settings
        assertFalse(state.claimImported(TunerType.AIRSPY_R820T, "Airspy USB Bus:2 Port:5"));
    }

    @Test
    public void importedConfigurationReplacesTheTunersDefaultConfiguration()
    {
        TunerConfigurationState state = new TunerConfigurationState();
        state.getTunerConfigurations().add(airspy("Airspy USB Bus:2 Port:4", 10_000_000, 0.0));
        importAirspy(state);

        assertTrue(state.claimImported(TunerType.AIRSPY_R820T, "Airspy USB Bus:2 Port:4"));
        assertEquals(1, state.getTunerConfigurations().size());
        assertEquals(-0.3, state.getTunerConfigurations().getFirst().getFrequencyCorrection());
    }

    @Test
    public void importedConfigurationPrefersTheSameUsbPort()
    {
        TunerConfigurationState imported = new TunerConfigurationState();
        imported.getTunerConfigurations().add(airspy("Airspy USB Bus:1 Port:1", 10_000_000, 1.0));
        imported.getTunerConfigurations().add(airspy("Airspy USB Bus:1 Port:2", 10_000_000, 2.0));
        TunerConfigurationState state = new TunerConfigurationState();
        assertEquals(2, state.importConfigurations(imported));
        assertEquals(2, state.copyWithoutRecordingTuners().getTunerConfigurations().size(), "Unused imports are exported");

        assertTrue(state.claimImported(TunerType.AIRSPY_R820T, "Airspy USB Bus:1 Port:2"));
        assertEquals(2.0, state.getTunerConfigurations().getFirst().getFrequencyCorrection());
    }

    @Test
    public void importNullIsNoOp()
    {
        TunerConfigurationState state = new TunerConfigurationState();
        assertEquals(0, state.importConfigurations(null));
        assertTrue(state.getTunerConfigurations().isEmpty());
    }
}

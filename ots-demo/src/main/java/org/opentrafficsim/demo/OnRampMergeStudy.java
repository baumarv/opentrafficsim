package org.opentrafficsim.demo;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.djunits.unit.DurationUnit;
import org.djunits.unit.FrequencyUnit;
import org.djunits.unit.SpeedUnit;
import org.djunits.value.vdouble.scalar.Acceleration;
import org.djunits.value.vdouble.scalar.Direction;
import org.djunits.value.vdouble.scalar.Duration;
import org.djunits.value.vdouble.scalar.Length;
import org.djunits.value.vdouble.scalar.Speed;
import org.djunits.value.vdouble.vector.DurationVector;
import org.djunits.value.vdouble.vector.FrequencyVector;
import org.djutils.cli.CliUtil;
import org.djutils.data.csv.CsvData;
import org.djutils.data.serialization.TextSerializationException;
import org.djutils.draw.point.Point2d;
import org.djutils.event.Event;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.base.logger.Logger;
import org.opentrafficsim.base.parameters.ParameterTypes;
import org.opentrafficsim.core.definitions.DefaultsNl;
import org.opentrafficsim.core.dsol.OtsSimulatorInterface;
import org.opentrafficsim.core.gtu.GtuTemplate;
import org.opentrafficsim.core.gtu.GtuType;
import org.opentrafficsim.core.network.LateralDirectionality;
import org.opentrafficsim.core.network.Link;
import org.opentrafficsim.core.network.LinkType;
import org.opentrafficsim.core.network.Node;
import org.opentrafficsim.core.gtu.GtuGenerator.GtuGeneratorPosition;
import org.opentrafficsim.kpi.interfaces.LaneData;
import org.opentrafficsim.kpi.sampling.SamplerData;
import org.opentrafficsim.kpi.sampling.SpaceTimeRegion;
import org.opentrafficsim.kpi.sampling.TrajectoryGroup;
import org.opentrafficsim.kpi.sampling.data.ExtendedDataType;
import org.opentrafficsim.kpi.sampling.data.ExtendedDataString;
import org.opentrafficsim.kpi.sampling.filter.FilterDataGtuType;
import org.opentrafficsim.kpi.sampling.filter.FilterDataType;
import org.opentrafficsim.road.definitions.DefaultsRoadNl;
import org.opentrafficsim.road.gtu.LaneBasedGtu;
import org.opentrafficsim.road.gtu.LaneBookkeeping;
import org.opentrafficsim.road.gtu.generator.GeneratorPositions.LaneBias;
import org.opentrafficsim.road.gtu.generator.GeneratorPositions.LaneBiases;
import org.opentrafficsim.road.gtu.generator.LaneBasedGtuGenerator;
import org.opentrafficsim.road.gtu.generator.characteristics.DefaultLaneBasedGtuCharacteristicsGeneratorOd;
import org.opentrafficsim.road.gtu.perception.RelativeLane;
import org.opentrafficsim.road.gtu.perception.categories.neighbors.NeighborsPerception;
import org.opentrafficsim.road.gtu.perception.structure.LaneStructure.Reachability;
import org.opentrafficsim.road.gtu.strategical.LaneBasedStrategicalRoutePlannerFactory;
import org.opentrafficsim.road.gtu.tactical.lmrs.Lmrs;
import org.opentrafficsim.road.gtu.tactical.lmrs.LmrsFactory;
import org.opentrafficsim.road.gtu.tactical.util.lmrs.LmrsParameters;
import org.opentrafficsim.road.gtu.tactical.util.lmrs.Synchronization;
import org.opentrafficsim.road.network.CrossSectionLink;
import org.opentrafficsim.road.network.Lane;
import org.opentrafficsim.road.network.LaneKeepingPolicy;
import org.opentrafficsim.road.network.LanePosition;
import org.opentrafficsim.road.network.LaneType;
import org.opentrafficsim.road.network.RoadNetwork;
import org.opentrafficsim.road.network.Stripe;
import org.opentrafficsim.road.network.factory.LaneFactory;
import org.opentrafficsim.road.network.object.detector.LoopDetector;
import org.opentrafficsim.road.network.sampling.GtuDataRoad;
import org.opentrafficsim.road.network.sampling.LaneDataRoad;
import org.opentrafficsim.road.network.sampling.RoadSampler;
import org.opentrafficsim.road.network.sampling.data.FilterDataLength;
import org.opentrafficsim.road.network.sampling.data.LeaderId;
import org.opentrafficsim.road.network.speed.LaneSpeedLimits;
import org.opentrafficsim.road.od.Categorization;
import org.opentrafficsim.road.od.Category;
import org.opentrafficsim.road.od.Interpolation;
import org.opentrafficsim.road.od.OdApplier;
import org.opentrafficsim.road.od.OdApplier.GeneratorObjects;
import org.opentrafficsim.road.od.OdMatrix;
import org.opentrafficsim.road.od.OdOptions;
import org.opentrafficsim.swing.script.AbstractSimulationScript;

import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.filter.Filter;
import ch.qos.logback.core.spi.FilterReply;
import nl.tudelft.simulation.jstats.distributions.DistContinuous;
import nl.tudelft.simulation.jstats.distributions.DistEmpiricalInterpolated;
import nl.tudelft.simulation.jstats.distributions.empirical.InterpolatedEmpiricalDistribution;
import nl.tudelft.simulation.jstats.streams.StreamInterface;
import picocli.CommandLine;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.OptionSpec;
import picocli.CommandLine.Option;

/**
 * Simulation study of merging at a motorway on-ramp with an acceleration lane. The script runs without animation (option
 * {@code --autorun}) and selects every model variant through command line options. The tactical model is the LMRS of
 * {@link LmrsFactory}, mixed in such that all of its options are available. The model variants of the study, V0, V1 and V2,
 * are defined at the top of this class ({@link Variant}) and selected with option {@code --variant}, e.g.
 *
 * <pre>
 * --variant=V0 --scenario=V0 --seed=1
 * </pre>
 *
 * which equals giving the options of the variant one by one,
 * {@code --synchronization=PASSIVE --cooperation=PASSIVE --gapAcceptance=INFORMED --relaxation=LMRS}. Without such options the defaults of {@link LmrsFactory} apply, with one exception: the perception according to Fuller is
 * off ({@code --fullerImplementation=NONE}) unless given otherwise. On the command line the default of {@link LmrsFactory} is
 * {@code ATTENTION_MATRIX}, with estimation errors, anticipation and all drivers over-estimating distance and speed, while the
 * field default and its documentation are {@code NONE}. Boolean options that are {@code true} by default are switched
 * off as {@code --option=false}; the negated form {@code --no-option} has no effect with {@link CliUtil}.
 * <p>
 * <b>Network</b><br>
 * A two-lane motorway with a single-lane on-ramp, derived from {@link RampMeteringDemo}. The ramp joins the main line at node
 * F, but continues on a separate link up to node B, where no lane change is possible. The acceleration lane B-C starts
 * {@value #ACCELERATION_LANE_START_M} m downstream of the main line origin and is {@value #ACCELERATION_LANE_LENGTH_M} m long;
 * it is separated from the main line by a block stripe that may only be crossed to the left. Position B and the length L of
 * B-C are the reference of the relative merge position x/L. The acceleration lane ends at C. From C to the end of the network
 * there is a shoulder along the main line, as in {@code ShortMerge}: its lane type is compatible with no GTU type, so it is
 * not part of the legal route graph and the route leads off the acceleration lane before C; but it is physically connected
 * to the end of the acceleration lane, and on a free way a vehicle that has not merged by C moves onto it
 * ({@code DeadEndUtil}) and merges from there, i.e. with x/L &gt; 1. The shoulder is not given a compatible lane type: the
 * legal route graph contains no shoulders, but would then get an edge from the acceleration lane to it, after which the
 * route incentive gives no desire to leave the acceleration lane. Neither is there a taper that narrows to zero width: a
 * vehicle on it moves onto the edge of the adjacent lane, where followers perceive it at a negative distance. The motorway
 * continues {@value #DOWNSTREAM_LENGTH_M} m downstream of C.
 * <p>
 * Speed limits are 120 km/h and 70 km/h on the ramp. The truck speed limit of 80 km/h is not a GTU type speed limit on the
 * lanes, but is part of the truck desired speed distribution (see below). This is deliberate: with a GTU type speed limit,
 * the desired speed model {@code AbstractIdm.IdmDesiredSpeedModel} returns 130 km/h times {@code fSpeed} instead of the
 * minimum of the lane and GTU type speed limits times their factors, which would make trucks 8% faster than drawn. Without a
 * GTU type speed limit the desired speed of every vehicle equals the drawn desired speed, with or without that behavior.
 * <p>
 * <b>Demand</b><br>
 * The default demand is a stylized demand profile derived from loop detector data of a German motorway on-ramp, linearly
 * interpolated between the support points of options {@code --demandTime}, {@code --mainDemand} and {@code --rampDemand}, and
 * scaled by {@code --demandFactor}. The default factor brings the peak of the profile just above the capacity of the merge.
 * <p>
 * <b>Desired speed</b><br>
 * Desired speeds are drawn from desired speed distributions of Weyland (2023), which include compliance with the speed limit:
 * passenger cars according to option {@code --carDesiredSpeed}, by default the distribution for a speed limit of 140 km/h at
 * low density ({@code carsLimit140_DensityLow}, 80 to 200 km/h, {@link CarDesiredSpeed}), and trucks according to option
 * {@code --truckDesiredSpeed}, by default the uniform distribution that Weyland assigns trucks under a displayed speed limit of
 * 120 km/h ({@link TruckDesiredSpeed}). Since the desired speed in OTS is the speed limit times a factor, {@code fSpeed} = v /
 * 120 km/h for the drawn desired speed v of cars and trucks. The maximum vehicle speed is set above the upper bound of each
 * distribution, such that no desired speed is truncated by the vehicle.
 * <p>
 * <b>Speed gain</b><br>
 * The speed difference at which the speed incentive gives full lane change desire, {@code vGain}, is 15 km/h for cars and
 * 30 km/h for trucks (options {@code --vGainCar} and {@code --vGainTruck}) instead of the LMRS default of 69.6 km/h. With the
 * default, a car following a truck at 85 km/h with a desired speed of 130 km/h has a speed incentive of only about 0.65, and
 * cars hardly overtake trucks; the free-flow speeds of the main line then stay far below the desired speeds.
 * <p>
 * Weyland, C. M. L. (2023). <i>Microscopic traffic flow simulation of motorways with variable speed limit control</i>.
 * Dissertation, Karlsruhe Institute of Technology.
 * <a href="https://doi.org/10.5445/IR/1000162768">doi:10.5445/IR/1000162768</a>
 * <p>
 * <b>Output</b> (option {@code --output}, in the folder of option {@code --outputFolder})<br>
 * <ul>
 * <li>{@code <run>_detectors.csv}: loop detectors per lane, 1-minute aggregation, 500 m upstream of the start of the
 * acceleration lane (B), at its start, at its end (C), 500 m downstream of its end, and on the ramp.</li>
 * <li>{@code <run>_trajectories.zip}: trajectories from 500 m upstream of the start of the acceleration lane to 500 m
 * downstream of its end, all lanes including the ramp lane next to the main line, the acceleration lane and the shoulder,
 * with GTU type, length, leader and follower, sampled every {@code --trajectoryInterval}. The sampler records whole lanes;
 * the area is selected when writing.</li>
 * <li>{@code <run>_queues.csv}: number of vehicles waiting at the main line and ramp origins, each minute.</li>
 * <li>{@code <run>_desiredSpeeds.csv}: per generated vehicle its GTU type, the time and link where it was generated,
 * {@code fSpeed} and the desired speed v0 = 120 km/h * {@code fSpeed} on the motorway, and its maximum speed. Read when the
 * generator reports the vehicle; this draws nothing and schedules nothing, so the run is the same with or without it.
 * Vehicles that are still waiting at an origin at the end of the run are not listed.</li>
 * <li>{@code <run>_errors.csv}: number of negative infinite accelerations the model reported, each minute. These are counted
 * instead of logged; the plan bounds each of them to -100 m/s<sup>2</sup>, which shows in the trajectories. Also the number
 * of vehicle pairs found overlapping (net gap below zero on a lane) in the checks on the grid of the trajectories.</li>
 * <li>{@code <run>_overlap.csv}: the first overlap, and the states of both vehicles in the {@value #OVERLAP_HISTORY_S} s
 * before it (position, speed, acceleration, lane change, lateral deviation, indicator, leader and follower by position).</li>
 * <li>{@code <run>_run.json}: commit, seed, time of the run and all options with their values.</li>
 * </ul>
 * Here {@code <run>} is the value of option {@code --scenario} followed by the seed.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Marvin Baumann
 */
public class OnRampMergeStudy extends AbstractSimulationScript
{

    /**
     * The model variants of the study, each a set of {@link LmrsFactory} options. Option {@code --variant=<V>} adds the options
     * of variant V to the command line, except those given explicitly, which keep their value; without {@code --variant} only
     * the explicit options and the defaults of {@link LmrsFactory} apply. Option {@code --scenario} only names the output and
     * selects nothing. The run lists of the study give the options of each variant explicitly, which is the same.
     */
    enum Variant
    {
        /** V0: synchronization and cooperation passive, gap acceptance INFORMED, lane change relaxation of the LMRS. */
        V0("--synchronization=PASSIVE", "--cooperation=PASSIVE", "--gapAcceptance=INFORMED", "--relaxation=LMRS"),

        /** V1: synchronization and cooperation passive, gap acceptance RELAXED, dynamic lane change relaxation. */
        V1("--synchronization=PASSIVE", "--cooperation=PASSIVE", "--gapAcceptance=RELAXED", "--relaxation=DYNAMIC"),

        /**
         * V2: synchronization ALIGN_GAP_MOVING, cooperation PASSIVE_MOVING, gap acceptance RELAXED, dynamic lane change
         * relaxation; these are the defaults of {@link LmrsFactory}, stated here so that the variant stays the same if they
         * change.
         */
        V2("--synchronization=ALIGN_GAP_MOVING", "--cooperation=PASSIVE_MOVING", "--gapAcceptance=RELAXED",
                "--relaxation=DYNAMIC");

        /** Command line options of the variant, each as {@code --name=value}. */
        private final List<String> options;

        /**
         * Constructor.
         * @param options command line options of the variant, each as {@code --name=value}
         */
        Variant(final String... options)
        {
            this.options = List.of(options);
        }

        /**
         * Returns the command line options of the variant.
         * @return command line options, each as {@code --name=value}
         */
        List<String> options()
        {
            return this.options;
        }
    }

    /** Position of the start of the acceleration lane (node B) from the main line origin, reference of x/L [m]. */
    static final double ACCELERATION_LANE_START_M = 3000.0;

    /** Length L of the acceleration lane, B-C, on which lane changes to the main line are possible [m]. */
    static final double ACCELERATION_LANE_LENGTH_M = 250.0;

    /** End of the ramp (node F), x-coordinate; from F to B the ramp lane is a separate link next to the main line [m]. */
    static final double RAMP_END_X_M = 2750.0;

    /** Length of the motorway downstream of the end of the acceleration lane [m]. */
    static final double DOWNSTREAM_LENGTH_M = 3000.0;

    /** Distance of the measurement area and outer detectors upstream of the start and downstream of the end [m]. */
    static final double MEASUREMENT_MARGIN_M = 500.0;

    /** Start of the on-ramp, x-coordinate [m]. */
    static final double RAMP_START_X_M = 2000.0;

    /** Start of the on-ramp, y-coordinate [m]. */
    static final double RAMP_START_Y_M = -25.0;

    /** Position of the ramp detector downstream of the start of the ramp [m]. */
    static final double RAMP_DETECTOR_M = 100.0;

    /** Lane width. */
    static final Length LANE_WIDTH = Length.ofSI(3.6);

    /** Speed limit on the motorway. */
    static final Speed SPEED_LIMIT = new Speed(120.0, SpeedUnit.KM_PER_HOUR);

    /** Speed limit on the ramp. */
    static final Speed SPEED_LIMIT_RAMP = new Speed(70.0, SpeedUnit.KM_PER_HOUR);

    /** Maximum car speed, above the upper bound of the car desired speed distribution. */
    static final Speed MAX_SPEED_CAR = new Speed(220.0, SpeedUnit.KM_PER_HOUR);

    /** Maximum truck speed, above the upper bound of the truck desired speed distribution. */
    static final Speed MAX_SPEED_TRUCK = new Speed(130.0, SpeedUnit.KM_PER_HOUR);

    /** Car length, as the NL default. */
    static final Length CAR_LENGTH = Length.ofSI(4.19);

    /** Car width, as the NL default. */
    static final Length CAR_WIDTH = Length.ofSI(1.7);

    /** Truck length, as the NL default. */
    static final Length TRUCK_LENGTH = Length.ofSI(12.0);

    /** Truck width, as the NL default. */
    static final Length TRUCK_WIDTH = Length.ofSI(2.55);

    /** Distance from the origin in which generated vehicles do not change lane, as in {@link RampMeteringDemo}. */
    static final Length NO_LANE_CHANGE_DISTANCE = Length.ofSI(300.0);

    /** Option of LmrsFactory for the implementation of perception according to Fuller, NONE in this study by default. */
    static final String FULLER_OPTION = "--fullerImplementation";

    /** Name of the option that selects a model variant. */
    static final String VARIANT_OPTION = "--variant";

    /** Duration of the history of vehicle states stored for the first overlap [s]. */
    static final double OVERLAP_HISTORY_S = 10.0;

    /** Aggregation period of the detectors and of the queue output. */
    static final Duration AGGREGATION_PERIOD = Duration.ofSI(60.0);

    /** Car desired speeds of the distribution {@code carsLimit140_DensityLow} (Weyland, 2023) [km/h]. */
    static final double[] CAR_LIMIT140_LOW_KMH = {80, 90, 100, 110, 120, 130, 140, 150, 160, 170, 180, 190, 200};

    /** Cumulative probabilities of the car desired speeds {@code carsLimit140_DensityLow} [-]. */
    static final double[] CAR_LIMIT140_LOW_CDF =
            {0.0, 0.036, 0.083, 0.156, 0.294, 0.448, 0.593, 0.721, 0.824, 0.893, 0.939, 0.959, 1.0};

    /** Car desired speeds of the distribution {@code carsLimit120_DensityLow} (Weyland, 2023) [km/h]. */
    static final double[] CAR_DESIRED_SPEED_KMH = {70, 80, 90, 100, 110, 120, 130, 140, 150, 160, 170, 180, 190, 200};

    /** Cumulative probabilities of the car desired speeds {@code carsLimit120_DensityLow} [-]. */
    static final double[] CAR_DESIRED_SPEED_CDF =
            {0.00, 0.012, 0.036, 0.083, 0.168, 0.322, 0.519, 0.691, 0.819, 0.903, 0.945, 0.963, 0.975, 1.0};

    /**
     * Truck desired speeds of the uniform distribution {@code trucksLimit100_DensityClass1_Modified} (Weyland, 2023), which
     * approximates the estimated distribution for a displayed speed limit of 100 km/h, 120 km/h or none, at low density
     * [km/h].
     */
    static final double[] TRUCK_LIMIT100_CLASS1_MODIFIED_KMH = {79, 100};

    /** Cumulative probabilities of the truck desired speeds {@code trucksLimit100_DensityClass1_Modified} [-]. */
    static final double[] TRUCK_LIMIT100_CLASS1_MODIFIED_CDF = {0, 1};

    /**
     * Truck desired speeds of the distribution {@code trucksLimit80_DensityClass1} (Weyland, 2023), estimated for a displayed
     * speed limit of 80 km/h at low density, 45 to 115 [km/h].
     */
    static final double[] TRUCK_LIMIT80_CLASS1_KMH = rangeKmh(45, 115);

    /** Cumulative probabilities of the truck desired speeds {@code trucksLimit80_DensityClass1} [-]. */
    static final double[] TRUCK_LIMIT80_CLASS1_CDF = {0, 0.00067691, 0.00203074, 0.00406149, 0.00676915, 0.01015372,
            0.01421521, 0.01890081, 0.02425845, 0.03024823, 0.03678745, 0.0429907, 0.04868473, 0.05434991, 0.05988261,
            0.06509267, 0.07039572, 0.07668485, 0.08315676, 0.09023607, 0.09904047, 0.1095835, 0.12139628, 0.13371123,
            0.14766425, 0.16421135, 0.18157865, 0.19973335, 0.22007222, 0.24281563, 0.26493046, 0.29013745, 0.31745135,
            0.3464613, 0.37871693, 0.4110963, 0.44448723, 0.48092874, 0.52199208, 0.56343708, 0.60562833, 0.64497465,
            0.68347451, 0.72356993, 0.75906739, 0.79175843, 0.82374684, 0.85217536, 0.87294308, 0.89208526, 0.90883523,
            0.92325841, 0.93534371, 0.94334721, 0.95088053, 0.95850818, 0.96459685, 0.96915725, 0.97407769, 0.97695795,
            0.98019824, 0.98379856, 0.98703885, 0.9899191, 0.99243933, 0.99459952, 0.99639968, 0.99783981, 0.9989199,
            0.99963997, 1};

    /** LMRS factory, with all of its command line options. */
    @Mixin
    private LmrsFactory<Lmrs> lmrsFactory = new LmrsFactory<>(Lmrs::new);

    /** Command line, to report all options with their values. */
    private CommandLine commandLine;

    /** Whether to generate output. */
    @Option(names = "--output", description = "Generate output.", negatable = true, defaultValue = "false")
    private boolean output;

    /** Output folder. */
    @Option(names = "--outputFolder", description = "Output folder.", defaultValue = ".")
    private String outputFolder;

    /** Model variant whose options are added to the command line, none if not given ({@link Variant}). */
    @Option(names = VARIANT_OPTION, description = "Model variant (V0, V1, V2) whose LMRS options are added to the command line, "
            + "options given explicitly keep their value.")
    private Variant variant;

    /** Scenario name, prefix of all output files. */
    @Option(names = "--scenario", description = "Scenario name, prefix of all output files.", defaultValue = "merge")
    private String scenario;

    /** Main demand string. */
    @Option(names = "--mainDemand", description = "Main line demand in veh/h at the support points of --demandTime.",
            defaultValue = "1800,1850,1900,1950,2000,2050,2100,2150,2200,2300,2350,2300,2350,2350,2300,2250,2200,2050,2000")
    private String mainDemandString;

    /** Ramp demand string. */
    @Option(names = "--rampDemand", description = "Ramp demand in veh/h at the support points of --demandTime.",
            defaultValue = "600,600,650,650,700,700,700,750,750,800,800,800,800,800,800,800,800,750,700")
    private String rampDemandString;

    /** Truck fraction string. */
    @Option(names = "--truckFraction",
            description = "Fraction of trucks in main line and ramp demand [0..1] at the support points of --demandTime, "
                    + "or a single value for all.",
            defaultValue = "0.18,0.19,0.18,0.18,0.17,0.17,0.16,0.16,0.15,0.16,0.15,0.16,0.15,0.15,0.15,0.14,0.15,0.14,0.15")
    private String truckFractionString;

    /** Demand time string. */
    @Option(names = "--demandTime", description = "Support points of the demand in min.",
            defaultValue = "0,15,30,45,60,75,90,105,120,135,150,165,180,195,210,225,240,255,270")
    private String demandTimeString;

    /** Demand factor. */
    @Option(names = "--demandFactor",
            description = "Factor applied to main line and ramp demand; the default brings the peak just above capacity.",
            defaultValue = "1.25")
    private double demandFactor;

    /** Car desired speed distribution. */
    @Option(names = "--carDesiredSpeed",
            description = "Car desired speed distribution (Weyland, 2023): LIMIT140_LOW or LIMIT120_LOW.",
            defaultValue = "LIMIT140_LOW")
    private CarDesiredSpeed carDesiredSpeed;

    /** Speed gain of cars. */
    @Option(names = "--vGainCar", description = "Speed difference of full speed lane change desire (vGain) of cars.",
            defaultValue = "15km/h")
    private Speed vGainCar;

    /** Speed gain of trucks. */
    @Option(names = "--vGainTruck", description = "Speed difference of full speed lane change desire (vGain) of trucks.",
            defaultValue = "30km/h")
    private Speed vGainTruck;

    /** Truck desired speed distribution. */
    @Option(names = "--truckDesiredSpeed",
            description = "Truck desired speed distribution (Weyland, 2023): LIMIT100_CLASS1_MODIFIED or LIMIT80_CLASS1.",
            defaultValue = "LIMIT100_CLASS1_MODIFIED")
    private TruckDesiredSpeed truckDesiredSpeed;

    /** Trajectory sampling interval. */
    @Option(names = "--trajectoryInterval", description = "Sampling interval of trajectories.", defaultValue = "0.5s")
    private Duration trajectoryInterval;

    /** Creep speed of synchronization, the LMRS default when not given. */
    @Option(names = "--vCreep", description = "Creep speed of synchronization (vCreep), default of the LMRS if not given.")
    private Speed creepSpeed;

    /** Headway relaxation time, the LMRS default when not given. */
    @Option(names = "--tau", description = "Headway relaxation time (tau), default of the LMRS if not given.")
    private Duration tau;

    /** Maximum car-following headway, the LMRS default when not given. */
    @Option(names = "--tMax", description = "Maximum car-following headway (Tmax), default of the LMRS if not given.")
    private Duration tMax;

    /** Maximum comfortable car-following deceleration, the LMRS default when not given. */
    @Option(names = "--b",
            description = "Maximum comfortable car-following deceleration (b), default of the LMRS if not given.")
    private Acceleration b;

    /** Main line car demand. */
    private FrequencyVector mainCarDemand;

    /** Main line truck demand. */
    private FrequencyVector mainTruckDemand;

    /** Ramp car demand. */
    private FrequencyVector rampCarDemand;

    /** Ramp truck demand. */
    private FrequencyVector rampTruckDemand;

    /** Demand time. */
    private DurationVector demandTime;

    /** Generators by origin node id. */
    private Map<String, GeneratorObjects> generators;

    /** Links of the main line origin and the ramp origin, to classify generator positions. */
    private String mainOriginLinkId;

    /** Link of the ramp origin. */
    private String rampOriginLinkId;

    /** Number of negative infinite accelerations reported by the model, per minute of simulation time. */
    private final Map<Integer, Integer> negativeInfiniteAccelerations = new TreeMap<>();

    /** Number of overlapping pairs found in the checks, per minute of simulation time. */
    private final Map<Integer, Integer> overlappingPairs = new TreeMap<>();

    /** State of all vehicles in the last checks. */
    private final Deque<List<GtuState>> overlapHistory = new ArrayDeque<>();

    /** Output rows of the first overlap, {@code null} as long as there is none. */
    private List<String> firstOverlap;

    /** Rows of the desired speed output, one per generated vehicle. */
    private final List<String> desiredSpeeds = new ArrayList<>();

    /** Queue rows: time [s], main line queue [veh], ramp queue [veh]. */
    private final List<double[]> queues = new ArrayList<>();

    /** Trajectory sampler. */
    private RoadSampler sampler;

    /** Extended data types of the trajectories, in the order of the columns. */
    private final Set<ExtendedDataType<?, ?, ?, ? super GtuDataRoad>> extendedDataTypes = new LinkedHashSet<>();

    /** Filter data types of the trajectories, in the order of the columns. */
    private final Set<FilterDataType<?, ? super GtuDataRoad>> filterDataTypes = new LinkedHashSet<>();

    /** Range [start, end] of the trajectories written per lane; lanes not in the map are written whole. */
    private final Map<Lane, Length[]> areaPerLane = new LinkedHashMap<>();

    /**
     * Constructor.
     */
    protected OnRampMergeStudy()
    {
        super("On-ramp merge study", "Merging at an on-ramp with an acceleration lane, LMRS variants by command line options");
    }

    /**
     * Main method.
     * @param args command line arguments
     * @throws Exception any exception
     */
    public static void main(final String[] args) throws Exception
    {
        // the same number format on every machine, for command line input and all output
        Locale.setDefault(Locale.ROOT);
        OnRampMergeStudy study = new OnRampMergeStudy();
        CliUtil.changeOptionDefault(study, "simulationTime", "16200s");
        // without perception according to Fuller unless given: the command line default of LmrsFactory is ATTENTION_MATRIX,
        // while the field default and its documentation are NONE; CliUtil.changeOptionDefault() cannot change the default of
        // an option of a mixin, so the option is added to the arguments
        List<String> arguments = new ArrayList<>(Arrays.asList(args));
        if (arguments.stream().noneMatch((arg) -> arg.startsWith(FULLER_OPTION)))
        {
            arguments.add(0, FULLER_OPTION + "=NONE");
        }
        addVariantOptions(arguments);
        study.commandLine = new CommandLine(study);
        CliUtil.execute(study.commandLine, arguments.toArray(new String[0]));
        double[] time = arrayFromString(study.demandTimeString);
        double[] main = scale(arrayFromString(study.mainDemandString), study.demandFactor);
        double[] ramp = scale(arrayFromString(study.rampDemandString), study.demandFactor);
        double[] truckFraction = study.truckFractions(time.length);
        study.demandTime = new DurationVector(time, DurationUnit.MINUTE);
        study.mainCarDemand = demand(main, truckFraction, false);
        study.mainTruckDemand = demand(main, truckFraction, true);
        study.rampCarDemand = demand(ramp, truckFraction, false);
        study.rampTruckDemand = demand(ramp, truckFraction, true);
        // count the error message on negative infinite accelerations instead of writing each to the log
        study.filterNegativeInfiniteAccelerations();
        try
        {
            study.start();
        }
        catch (Exception exception)
        {
            // without animation, a failed run should end the process rather than leave it waiting
            exception.printStackTrace();
            if (study.isAutorun())
            {
                System.exit(1);
            }
            throw exception;
        }
    }

    /**
     * Adds the options of the variant of option {@code --variant} (given as {@code --variant=<V>}) at the start of the
     * arguments, except those whose option is given explicitly. The options of {@link LmrsFactory} hold a list of values, one
     * per GTU type; given twice, the values would be appended rather than replaced, hence the explicit ones are not repeated.
     * @param arguments command line arguments, changed in place
     * @throws IllegalArgumentException if the variant is not one of {@link Variant}
     */
    static void addVariantOptions(final List<String> arguments)
    {
        Optional<String> name = arguments.stream().filter((arg) -> arg.startsWith(VARIANT_OPTION + "="))
                .map((arg) -> arg.substring(VARIANT_OPTION.length() + 1)).findFirst();
        if (name.isEmpty())
        {
            return;
        }
        List<String> options = Variant.valueOf(name.get()).options();
        for (int i = options.size() - 1; i >= 0; i--)
        {
            String option = options.get(i);
            String optionName = option.substring(0, option.indexOf('='));
            if (arguments.stream().noneMatch((arg) -> arg.equals(optionName) || arg.startsWith(optionName + "=")))
            {
                arguments.add(0, option);
            }
        }
    }

    /**
     * Returns the truck fraction at each support point; a single value applies to all.
     * @param n number of support points
     * @return truck fraction at each support point
     */
    private double[] truckFractions(final int n)
    {
        double[] values = arrayFromString(this.truckFractionString);
        if (values.length == 1)
        {
            double[] out = new double[n];
            Arrays.fill(out, values[0]);
            return out;
        }
        return values;
    }

    /**
     * Returns the car or truck part of a demand.
     * @param total total demand at each support point [veh/h]
     * @param truckFraction truck fraction at each support point
     * @param trucks whether to return the truck part, otherwise the car part
     * @return car or truck part of the demand
     */
    private static FrequencyVector demand(final double[] total, final double[] truckFraction, final boolean trucks)
    {
        double[] out = new double[total.length];
        for (int i = 0; i < total.length; i++)
        {
            out[i] = total[i] * (trucks ? truckFraction[i] : 1.0 - truckFraction[i]);
        }
        return new FrequencyVector(out, FrequencyUnit.PER_HOUR);
    }

    @Override
    public void check() throws Exception
    {
        super.check();
        Throw.when(this.demandFactor < 0.0, IllegalArgumentException.class, "Demand factor should be positive.");
        int n = arrayFromString(this.demandTimeString).length;
        Throw.when(arrayFromString(this.mainDemandString).length != n || arrayFromString(this.rampDemandString).length != n,
                IllegalArgumentException.class, "Main and ramp demand should have as many values as the demand time.");
        double[] truckFraction = arrayFromString(this.truckFractionString);
        Throw.when(truckFraction.length != 1 && truckFraction.length != n, IllegalArgumentException.class,
                "Truck fraction should have one value, or as many values as the demand time.");
        Throw.when(Arrays.stream(truckFraction).anyMatch((f) -> f < 0.0 || f > 1.0), IllegalArgumentException.class,
                "Truck fraction should be in the range [0..1].");
        Throw.when(this.trajectoryInterval.si <= 0.0, IllegalArgumentException.class,
                "Trajectory interval should be positive.");
    }

    /**
     * Returns an array from a comma-separated string.
     * @param str string
     * @return array
     */
    private static double[] arrayFromString(final String str)
    {
        return Arrays.stream(str.split(",")).mapToDouble((s) -> Double.parseDouble(s.trim())).toArray();
    }

    /**
     * Returns a scaled copy of the array.
     * @param values values
     * @param factor factor
     * @return scaled copy of the array
     */
    private static double[] scale(final double[] values, final double factor)
    {
        return Arrays.stream(values).map((v) -> v * factor).toArray();
    }

    /**
     * Returns the speeds from {@code from} to {@code to} in steps of 1 km/h.
     * @param from first speed [km/h]
     * @param to last speed [km/h]
     * @return speeds from {@code from} to {@code to} in steps of 1 km/h
     */
    private static double[] rangeKmh(final int from, final int to)
    {
        double[] out = new double[to - from + 1];
        for (int i = 0; i < out.length; i++)
        {
            out[i] = from + i;
        }
        return out;
    }

    @Override
    protected RoadNetwork setupSimulation(final OtsSimulatorInterface sim) throws Exception
    {
        RoadNetwork network = new RoadNetwork("OnRampMergeStudy", sim);
        GtuType car = DefaultsNl.CAR;
        GtuType truck = DefaultsNl.TRUCK;

        // network as in RampMeteringDemo: main line A-B, ramp E-F-B (F-B is a separate link next to the main line, no lane
        // changes), acceleration lane B-C, motorway C-D
        double accelerationLaneEnd = ACCELERATION_LANE_START_M + ACCELERATION_LANE_LENGTH_M;
        double end = accelerationLaneEnd + DOWNSTREAM_LENGTH_M;
        Node nodeA = new Node(network, "A", new Point2d(0.0, 0.0), Direction.ZERO);
        Node nodeB = new Node(network, "B", new Point2d(ACCELERATION_LANE_START_M, 0.0), Direction.ZERO);
        Node nodeC = new Node(network, "C", new Point2d(accelerationLaneEnd, 0.0), Direction.ZERO);
        Node nodeD = new Node(network, "D", new Point2d(end, 0.0), Direction.ZERO);
        Node nodeE = new Node(network, "E", new Point2d(RAMP_START_X_M, RAMP_START_Y_M), Direction.ZERO);
        Node nodeF = new Node(network, "F", new Point2d(RAMP_END_X_M, 0.0), Direction.ZERO);

        LinkType freeway = DefaultsNl.FREEWAY;
        LaneKeepingPolicy policy = LaneKeepingPolicy.KEEPRIGHT;
        LaneType freewayLane = DefaultsRoadNl.FREEWAY;
        // no GTU type speed limit for trucks: the truck desired speed distribution includes the truck speed limit
        LaneSpeedLimits speedLimit = new LaneSpeedLimits(SPEED_LIMIT);
        LaneSpeedLimits rampSpeedLimits = new LaneSpeedLimits(SPEED_LIMIT_RAMP);
        Length rampOffset = LANE_WIDTH.times(1.5).neg();
        List<Lane> lanesAB = new LaneFactory(network, nodeA, nodeB, freeway, sim, policy)
                .leftToRight(1.0, LANE_WIDTH, freewayLane, speedLimit).addLanes(DefaultsRoadNl.DASHED).getLanes();
        List<Lane> lanesEF = new LaneFactory(network, nodeE, nodeF, freeway, sim, policy).setOffsetEnd(rampOffset)
                .leftToRight(0.5, LANE_WIDTH, freewayLane, rampSpeedLimits).addLanes().getLanes();
        List<Lane> lanesFB = new LaneFactory(network, nodeF, nodeB, freeway, sim, policy).setOffsetStart(rampOffset)
                .setOffsetEnd(rampOffset).leftToRight(0.5, LANE_WIDTH, freewayLane, speedLimit).addLanes().getLanes();
        // acceleration lane: block stripe, which may only be crossed to the left
        List<Stripe> stripes = new ArrayList<>();
        List<Lane> lanesBC = new LaneFactory(network, nodeB, nodeC, freeway, sim, policy)
                .leftToRight(1.0, LANE_WIDTH, freewayLane, speedLimit)
                .addLanes(stripes, DefaultsRoadNl.DASHED, DefaultsRoadNl.BLOCK).getLanes();
        stripes.get(2).addPermeability(DefaultsNl.VEHICLE, LateralDirectionality.LEFT);
        // after the end of the acceleration lane, a shoulder along the main line up to D, as in ShortMerge: no GTU type is
        // compatible with it, so it is not in the legal route graph, but it is physically connected to the end of the
        // acceleration lane at C
        LaneType shoulderType = new LaneType("SHOULDER");
        List<Lane> lanesCD = new LaneFactory(network, nodeC, nodeD, freeway, sim, policy)
                .leftToRight(1.0, LANE_WIDTH, freewayLane, speedLimit).addLanes(DefaultsRoadNl.DASHED)
                .addShoulder(LANE_WIDTH, LateralDirectionality.RIGHT, shoulderType).getLanes();
        // the shoulder is sampled, such that a vehicle on it would show in the trajectories
        List<Lane> lanesCDAndShoulder = new ArrayList<>(lanesCD.get(0).getLink().getLanesAndShoulders());
        this.mainOriginLinkId = lanesAB.get(0).getLink().getId();
        this.rampOriginLinkId = lanesEF.get(0).getLink().getId();

        // detectors, 1-minute aggregation
        Length detectorLength = Length.ZERO;
        Length upstream = Length.ofSI(ACCELERATION_LANE_START_M - MEASUREMENT_MARGIN_M);
        addDetectors("up", lanesAB, upstream, detectorLength);
        addDetectors("start", lanesBC, Length.ZERO, detectorLength);
        addDetectors("end", lanesCD, Length.ZERO, detectorLength);
        addDetectors("down", lanesCD, Length.ofSI(MEASUREMENT_MARGIN_M), detectorLength);
        addDetectors("ramp", lanesEF, Length.ofSI(RAMP_DETECTOR_M), detectorLength);

        // trajectories on the links A-B, F-B, B-C and C-D, including the shoulder; the sampler records whole lanes, and only
        // the area from 500 m upstream of B to 500 m downstream of C is written (areaPerLane)
        if (this.output)
        {
            this.extendedDataTypes.add(new LeaderId());
            this.extendedDataTypes.add(new FollowerId());
            this.filterDataTypes.add(new FilterDataGtuType());
            this.filterDataTypes.add(new FilterDataLength());
            RoadSampler.Factory factory = RoadSampler.build(network);
            this.extendedDataTypes.forEach(factory::registerExtendedDataType);
            this.filterDataTypes.forEach(factory::registerFilterDataType);
            this.sampler = factory.setFrequency(this.trajectoryInterval.reciprocal()).create();
            for (List<Lane> lanes : List.of(lanesAB, lanesFB, lanesBC, lanesCDAndShoulder))
            {
                for (Lane lane : lanes)
                {
                    this.sampler.registerSpaceTimeRegion(new SpaceTimeRegion<>(new LaneDataRoad(lane), Length.ZERO,
                            lane.getLength(), Duration.ZERO, getSimulationTime()));
                }
            }
            for (Lane lane : lanesAB)
            {
                this.areaPerLane.put(lane, new Length[] {Length.ofSI(ACCELERATION_LANE_START_M - MEASUREMENT_MARGIN_M),
                        lane.getLength()});
            }
            for (Lane lane : lanesCDAndShoulder)
            {
                this.areaPerLane.put(lane, new Length[] {Length.ZERO, Length.ofSI(MEASUREMENT_MARGIN_M)});
            }
        }

        // model
        StreamInterface stream = sim.getModel().getStream("generation");
        this.lmrsFactory.setStream(stream);
        addDesiredSpeed(car, truck, stream);
        addSpeedGain(car, truck);
        addSensitivityParameters();

        // demand
        List<Node> origins = new ArrayList<>(List.of(nodeA, nodeE));
        List<Node> destinations = new ArrayList<>(List.of(nodeD));
        Categorization categorization = new Categorization("gtuType", GtuType.class);
        OdMatrix od = new OdMatrix("merge", origins, destinations, categorization, this.demandTime, Interpolation.LINEAR);
        Category carCategory = new Category(categorization, car);
        Category truckCategory = new Category(categorization, truck);
        od.putDemandVector(nodeA, nodeD, carCategory, this.mainCarDemand);
        od.putDemandVector(nodeA, nodeD, truckCategory, this.mainTruckDemand);
        od.putDemandVector(nodeE, nodeD, carCategory, this.rampCarDemand);
        od.putDemandVector(nodeE, nodeD, truckCategory, this.rampTruckDemand);
        Set<GtuTemplate> templates = new LinkedHashSet<>();
        templates.add(new GtuTemplate(car, () -> CAR_LENGTH, () -> CAR_WIDTH, () -> MAX_SPEED_CAR));
        templates.add(new GtuTemplate(truck, () -> TRUCK_LENGTH, () -> TRUCK_WIDTH, () -> MAX_SPEED_TRUCK));
        OdOptions odOptions = new OdOptions();
        odOptions.set(OdOptions.GTU_TYPE,
                new DefaultLaneBasedGtuCharacteristicsGeneratorOd.Factory(
                        new LaneBasedStrategicalRoutePlannerFactory(this.lmrsFactory, this.lmrsFactory)).setTemplates(templates)
                        .create());
        odOptions.set(OdOptions.BOOKKEEPING, LaneBookkeeping.INSTANT);
        odOptions.set(OdOptions.LANE_BIAS,
                new LaneBiases().addBias(car, LaneBias.WEAK_LEFT).addBias(truck, LaneBias.TRUCK_RIGHT));
        odOptions.set(OdOptions.NO_LC_DIST, NO_LANE_CHANGE_DISTANCE);
        this.generators = OdApplier.applyOd(network, od, odOptions, DefaultsNl.ROAD_USERS);

        // queues at the origins, each minute, and overlapping vehicles, on the grid of the trajectories
        if (this.output)
        {
            // desired speed of each generated vehicle, read when the generator reports it
            for (GeneratorObjects generatorObjects : this.generators.values())
            {
                generatorObjects.generator().addListener(this::recordDesiredSpeed, LaneBasedGtuGenerator.GTU_GENERATED_EVENT);
            }
            sim.scheduleEventRel(AGGREGATION_PERIOD, this::measureQueues);
            sim.scheduleEventRel(this.trajectoryInterval, this::checkOverlaps);
        }
        return network;
    }

    /**
     * Adds a loop detector on each lane.
     * @param id id prefix of the detectors
     * @param lanes lanes
     * @param position position on each lane
     * @param detectorLength detector length
     * @throws Exception on network exception
     */
    private void addDetectors(final String id, final List<Lane> lanes, final Length position, final Length detectorLength)
            throws Exception
    {
        int laneNumber = 1;
        for (Lane lane : lanes)
        {
            new LoopDetector(id + laneNumber, new LanePosition(lane, position), detectorLength, DefaultsNl.LOOP_DETECTOR,
                    AGGREGATION_PERIOD, AGGREGATION_PERIOD, LoopDetector.MEAN_SPEED, LoopDetector.OCCUPANCY);
            laneNumber++;
        }
    }

    /**
     * Sets the desired speed distributions through the parameter factory of the LMRS: {@code fSpeed} = v / 120 km/h for cars
     * and trucks, with v drawn from the distribution of the GTU type, such that the desired speed 120 km/h * fSpeed equals v
     * on the motorway.
     * @param car car GTU type
     * @param truck truck GTU type
     * @param stream random number stream
     */
    private void addDesiredSpeed(final GtuType car, final GtuType truck, final StreamInterface stream)
    {
        double limit = SPEED_LIMIT.getInUnit(SpeedUnit.KM_PER_HOUR);
        this.lmrsFactory.addParameter(car, ParameterTypes.FSPEED,
                new ScaledDistribution(this.carDesiredSpeed.distribution(stream), 1.0 / limit));
        this.lmrsFactory.addParameter(truck, ParameterTypes.FSPEED,
                new ScaledDistribution(this.truckDesiredSpeed.distribution(stream), 1.0 / limit));
    }

    /**
     * Sets the speed gain {@code vGain} of cars and trucks through the parameter factory of the LMRS.
     * @param car car GTU type
     * @param truck truck GTU type
     */
    private void addSpeedGain(final GtuType car, final GtuType truck)
    {
        this.lmrsFactory.addParameter(car, LmrsParameters.VGAIN, this.vGainCar);
        this.lmrsFactory.addParameter(truck, LmrsParameters.VGAIN, this.vGainTruck);
    }

    /**
     * Car desired speed distributions (Weyland, 2023), at low density.
     */
    enum CarDesiredSpeed
    {
        /** {@code carsLimit140_DensityLow}: estimated distribution for a speed limit of 140 km/h, 80 to 200 km/h. */
        LIMIT140_LOW(CAR_LIMIT140_LOW_KMH, CAR_LIMIT140_LOW_CDF),

        /** {@code carsLimit120_DensityLow}: estimated distribution for a speed limit of 120 km/h, 70 to 200 km/h. */
        LIMIT120_LOW(CAR_DESIRED_SPEED_KMH, CAR_DESIRED_SPEED_CDF);

        /** Desired speeds [km/h]. */
        private final double[] speedsKmh;

        /** Cumulative probabilities [-]. */
        private final double[] cumulativeProbabilities;

        /**
         * Constructor.
         * @param speedsKmh desired speeds [km/h]
         * @param cumulativeProbabilities cumulative probabilities [-]
         */
        CarDesiredSpeed(final double[] speedsKmh, final double[] cumulativeProbabilities)
        {
            this.speedsKmh = speedsKmh;
            this.cumulativeProbabilities = cumulativeProbabilities;
        }

        /**
         * Returns the distribution.
         * @param stream random number stream
         * @return distribution, values in km/h
         */
        DistContinuous distribution(final StreamInterface stream)
        {
            return empirical(stream, this.speedsKmh, this.cumulativeProbabilities);
        }
    }

    /**
     * Truck desired speed distributions (Weyland, 2023). Weyland distinguishes the speed limit shown by a variable speed limit
     * system; for a displayed limit of 120 km/h, and without display, her acceptance model assigns trucks the distribution of
     * 100 km/h (Table A.8), which she approximates by a uniform distribution in the calibrated model.
     */
    enum TruckDesiredSpeed
    {
        /** {@code trucksLimit100_DensityClass1_Modified}: uniform 79 to 100 km/h, displayed limit 100 or 120 km/h or none. */
        LIMIT100_CLASS1_MODIFIED(TRUCK_LIMIT100_CLASS1_MODIFIED_KMH, TRUCK_LIMIT100_CLASS1_MODIFIED_CDF),

        /** {@code trucksLimit80_DensityClass1}: estimated distribution for a displayed limit of 80 km/h, 45 to 115 km/h. */
        LIMIT80_CLASS1(TRUCK_LIMIT80_CLASS1_KMH, TRUCK_LIMIT80_CLASS1_CDF);

        /** Desired speeds [km/h]. */
        private final double[] speedsKmh;

        /** Cumulative probabilities [-]. */
        private final double[] cumulativeProbabilities;

        /**
         * Constructor.
         * @param speedsKmh desired speeds [km/h]
         * @param cumulativeProbabilities cumulative probabilities [-]
         */
        TruckDesiredSpeed(final double[] speedsKmh, final double[] cumulativeProbabilities)
        {
            this.speedsKmh = speedsKmh;
            this.cumulativeProbabilities = cumulativeProbabilities;
        }

        /**
         * Returns the distribution.
         * @param stream random number stream
         * @return distribution, values in km/h
         */
        DistContinuous distribution(final StreamInterface stream)
        {
            return empirical(stream, this.speedsKmh, this.cumulativeProbabilities);
        }
    }

    /**
     * Returns an interpolated empirical distribution.
     * @param stream random number stream
     * @param values values
     * @param cumulativeProbabilities cumulative probabilities
     * @return interpolated empirical distribution
     */
    private static DistContinuous empirical(final StreamInterface stream, final double[] values,
            final double[] cumulativeProbabilities)
    {
        Number[] numbers = Arrays.stream(values).boxed().toArray(Number[]::new);
        return new DistEmpiricalInterpolated(stream,
                new InterpolatedEmpiricalDistribution(numbers, cumulativeProbabilities.clone()));
    }

    /**
     * Sets the parameters for the sensitivity analysis that were given on the command line, for all GTU types.
     */
    private void addSensitivityParameters()
    {
        if (this.creepSpeed != null)
        {
            this.lmrsFactory.addParameter(Synchronization.CREEP_SPEED, this.creepSpeed);
        }
        if (this.tau != null)
        {
            this.lmrsFactory.addParameter(ParameterTypes.TAU, this.tau);
        }
        if (this.tMax != null)
        {
            this.lmrsFactory.addParameter(ParameterTypes.TMAX, this.tMax);
        }
        if (this.b != null)
        {
            this.lmrsFactory.addParameter(ParameterTypes.B, this.b);
        }
    }

    /**
     * Stores the GTU type, the time and link of generation, {@code fSpeed}, the desired speed on the motorway and the maximum
     * speed of a generated vehicle. Only reads the vehicle.
     * @param event event of the generator, with the generated vehicle as content
     */
    private void recordDesiredSpeed(final Event event)
    {
        LaneBasedGtu gtu = (LaneBasedGtu) event.getContent();
        double fSpeed = gtu.getParameters().getOptionalParameter(ParameterTypes.FSPEED).orElse(Double.NaN);
        this.desiredSpeeds.add(String.format("%s,%s,%.3f,%s,%.6f,%.3f,%.3f", gtu.getId(), gtu.getType().getId(),
                getSimulator().getSimulatorTime().si, gtu.getPosition().lane().getLink().getId(), fSpeed,
                fSpeed * SPEED_LIMIT.getInUnit(SpeedUnit.KM_PER_HOUR), gtu.getMaximumSpeed().getInUnit(SpeedUnit.KM_PER_HOUR)));
    }

    /**
     * Stores the number of vehicles waiting at the main line and ramp origins, and schedules the next measurement.
     */
    private void measureQueues()
    {
        int mainQueue = 0;
        int rampQueue = 0;
        for (GeneratorObjects generatorObjects : this.generators.values())
        {
            for (GtuGeneratorPosition position : generatorObjects.generator().getPositions())
            {
                if (position.getId().contains("@" + this.mainOriginLinkId + "."))
                {
                    mainQueue += position.getQueueSize();
                }
                else if (position.getId().contains("@" + this.rampOriginLinkId + "."))
                {
                    rampQueue += position.getQueueSize();
                }
            }
        }
        this.queues.add(new double[] {getSimulator().getSimulatorTime().si, mainQueue, rampQueue});
        getSimulator().scheduleEventRel(AGGREGATION_PERIOD, this::measureQueues);
    }

    /**
     * Checks all lanes for vehicles that overlap their leader (net gap below zero, also across a link boundary), counts the
     * overlapping pairs per minute, keeps the state of all vehicles of the last {@value #OVERLAP_HISTORY_S} s, and stores
     * the history of both vehicles of the first overlap. The leader and follower are those on the lane by position, not as
     * perceived, such that the check does not use the perception of the vehicles.
     */
    private void checkOverlaps()
    {
        double t = getSimulator().getSimulatorTime().si;
        List<GtuState> states = new ArrayList<>();
        List<String[]> overlaps = new ArrayList<>();
        for (Link link : getNetwork().getLinkMap().values())
        {
            for (Lane lane : ((CrossSectionLink) link).getLanesAndShoulders())
            {
                List<LaneBasedGtu> gtus = new ArrayList<>(lane.getGtuList().toList());
                gtus.sort(Comparator.comparingDouble((g) -> g.getPosition(lane).si));
                for (int i = 0; i < gtus.size(); i++)
                {
                    LaneBasedGtu gtu = gtus.get(i);
                    double front = gtu.getPosition(lane, gtu.getFront()).si;
                    LaneBasedGtu leader = null;
                    double gap = Double.NaN;
                    if (i < gtus.size() - 1)
                    {
                        leader = gtus.get(i + 1);
                        gap = leader.getPosition(lane, leader.getRear()).si - front;
                    }
                    else
                    {
                        // first vehicle on a downstream lane
                        for (Lane next : lane.nextLanes(gtu.getType()))
                        {
                            for (LaneBasedGtu candidate : next.getGtuList())
                            {
                                double g = lane.getLength().si - front + candidate.getPosition(next, candidate.getRear()).si;
                                if (Double.isNaN(gap) || g < gap)
                                {
                                    gap = g;
                                    leader = candidate;
                                }
                            }
                        }
                    }
                    states.add(new GtuState(t, gtu.getId(), gtu.getType().getId(), link.getId(), lane.getId(),
                            gtu.getPosition(lane).si, front, gtu.getPosition(lane, gtu.getRear()).si, gtu.getSpeed().si,
                            gtu.getAcceleration().si, gtu.getLaneChangeDirection().toString(), gtu.getDeviation().si,
                            gtu.getTurnIndicatorStatus().toString(), leader == null ? "" : leader.getId(),
                            i > 0 ? gtus.get(i - 1).getId() : "", gap));
                    if (leader != null && gap < 0.0)
                    {
                        overlaps.add(new String[] {gtu.getId(), leader.getId(), link.getId(), lane.getId(),
                                String.format("%.3f", gap)});
                    }
                }
            }
        }
        this.overlapHistory.addLast(states);
        while (this.overlapHistory.size() > OVERLAP_HISTORY_S / this.trajectoryInterval.si + 1)
        {
            this.overlapHistory.removeFirst();
        }
        if (!overlaps.isEmpty())
        {
            this.overlappingPairs.merge((int) (t / AGGREGATION_PERIOD.si), overlaps.size(), Integer::sum);
            if (this.firstOverlap == null)
            {
                String[] first = overlaps.get(0);
                this.firstOverlap = new ArrayList<>();
                this.firstOverlap.add(String.format("event,%.3f,%s,,%s,%s,,,,,,,,,%s,,%s", t, first[0], first[2], first[3],
                        first[1], first[4]));
                for (List<GtuState> snapshot : this.overlapHistory)
                {
                    for (GtuState state : snapshot)
                    {
                        if (state.gtuId().equals(first[0]) || state.gtuId().equals(first[1]))
                        {
                            this.firstOverlap.add((state.gtuId().equals(first[0]) ? "follower," : "leader,") + state.toCsv());
                        }
                    }
                }
            }
        }
        getSimulator().scheduleEventRel(this.trajectoryInterval, this::checkOverlaps);
    }

    /**
     * State of a vehicle on a lane, for the overlap check.
     * @param t simulation time [s]
     * @param gtuId GTU id
     * @param gtuType GTU type id
     * @param linkId link id
     * @param laneId lane id
     * @param xRef position of the reference point on the lane [m]
     * @param xFront position of the front on the lane [m]
     * @param xRear position of the rear on the lane [m]
     * @param v speed [m/s]
     * @param a acceleration [m/s2]
     * @param laneChange lane change direction
     * @param deviation lateral deviation from the lane center [m]
     * @param indicator turn indicator status
     * @param leaderId id of the next vehicle downstream on this or the next lane, by position
     * @param followerId id of the previous vehicle on this lane, by position
     * @param netGap net gap to the leader [m]
     */
    private record GtuState(double t, String gtuId, String gtuType, String linkId, String laneId, double xRef, double xFront,
            double xRear, double v, double a, String laneChange, double deviation, String indicator, String leaderId,
            String followerId, double netGap)
    {
        /**
         * Returns the state as CSV without the role.
         * @return state as CSV without the role
         */
        String toCsv()
        {
            return String.format("%.3f,%s,%s,%s,%s,%.3f,%.3f,%.3f,%.3f,%.3f,%s,%.3f,%s,%s,%s,%.3f", this.t, this.gtuId,
                    this.gtuType, this.linkId, this.laneId, this.xRef, this.xFront, this.xRear, this.v, this.a,
                    this.laneChange, this.deviation, this.indicator, this.leaderId, this.followerId, this.netGap);
        }
    }

    /**
     * Returns the trajectories within the area of interest: whole lanes of F-B and B-C, and the part of the lanes of A-B and
     * C-D in {@code areaPerLane}. Samples within the area are taken unchanged; a trajectory that crosses the start or end of
     * the area within a lane gets one point interpolated at that position, as {@code TrajectoryGroup.getTrajectoryGroup()}
     * provides.
     * @return trajectories within the area of interest
     */
    private SamplerData<GtuDataRoad> areaSamplerData()
    {
        AreaSamplerData area = new AreaSamplerData(this.extendedDataTypes, this.filterDataTypes);
        SamplerData<GtuDataRoad> all = this.sampler.getSamplerData();
        for (LaneData<?> laneData : all.getLanes())
        {
            TrajectoryGroup<GtuDataRoad> group = all.getTrajectoryGroup(laneData).orElseThrow();
            Length[] range = this.areaPerLane.get(((LaneDataRoad) laneData).getLane());
            area.put(laneData, range == null ? group : group.getTrajectoryGroup(range[0], range[1]));
        }
        return area;
    }

    /**
     * Sampler data that can be filled with trajectory groups, to write only the area of interest.
     */
    static class AreaSamplerData extends SamplerData<GtuDataRoad>
    {
        /**
         * Constructor.
         * @param extendedDataTypes extended data types
         * @param filterDataTypes filter data types
         */
        AreaSamplerData(final Set<ExtendedDataType<?, ?, ?, ? super GtuDataRoad>> extendedDataTypes,
                final Set<FilterDataType<?, ? super GtuDataRoad>> filterDataTypes)
        {
            super(extendedDataTypes, filterDataTypes);
        }

        /**
         * Stores a trajectory group for a lane.
         * @param lane lane
         * @param trajectoryGroup trajectory group
         */
        void put(final LaneData<?> lane, final TrajectoryGroup<GtuDataRoad> trajectoryGroup)
        {
            putTrajectoryGroup(lane, trajectoryGroup);
        }
    }

    @Override
    protected void onSimulationEnd()
    {
        if (!this.output)
        {
            return;
        }
        String run = String.format("%s_%02d", this.scenario, getSeed());
        Path folder = Path.of(this.outputFolder);
        try
        {
            Files.createDirectories(folder);
            CsvData.writeData(folder.resolve(run + "_detectors.csv").toString(),
                    folder.resolve(run + "_detectors.csv.header").toString(), LoopDetector.asTablePeriodicData(getNetwork()));
            areaSamplerData().writeToFile(folder.resolve(run + "_trajectories.zip").toString(),
                    SamplerData.Compression.ZIP);
            try (BufferedWriter writer = Files.newBufferedWriter(folder.resolve(run + "_queues.csv")))
            {
                writer.write("t[s],mainQueue[veh],rampQueue[veh]");
                writer.newLine();
                for (double[] row : this.queues)
                {
                    writer.write(String.format("%.1f,%d,%d", row[0], (int) row[1], (int) row[2]));
                    writer.newLine();
                }
            }
            try (BufferedWriter writer = Files.newBufferedWriter(folder.resolve(run + "_desiredSpeeds.csv")))
            {
                writer.write("gtuId,gtuType,t[s],linkId,fSpeed[-],v0[km/h],vMax[km/h]");
                writer.newLine();
                for (String row : this.desiredSpeeds)
                {
                    writer.write(row);
                    writer.newLine();
                }
            }
            try (BufferedWriter writer = Files.newBufferedWriter(folder.resolve(run + "_errors.csv")))
            {
                writer.write("t[s],negativeInfiniteAcceleration[-],overlappingPairs[-]");
                writer.newLine();
                int minutes = (int) Math.ceil(getSimulationTime().si / AGGREGATION_PERIOD.si);
                for (int minute = 0; minute < minutes; minute++)
                {
                    writer.write(String.format("%.1f,%d,%d", minute * AGGREGATION_PERIOD.si,
                            this.negativeInfiniteAccelerations.getOrDefault(minute, 0),
                            this.overlappingPairs.getOrDefault(minute, 0)));
                    writer.newLine();
                }
            }
            try (BufferedWriter writer = Files.newBufferedWriter(folder.resolve(run + "_overlap.csv")))
            {
                writer.write("role,t[s],gtuId,gtuType,linkId,laneId,xRef[m],xFront[m],xRear[m],v[m/s],a[m/s2],laneChange,"
                        + "deviation[m],indicator,leaderId,followerId,netGap[m]");
                writer.newLine();
                for (String row : this.firstOverlap == null ? new ArrayList<String>() : this.firstOverlap)
                {
                    writer.write(row);
                    writer.newLine();
                }
            }
            Files.writeString(folder.resolve(run + "_run.json"), runJson(), StandardCharsets.UTF_8);
        }
        catch (IOException | TextSerializationException exception)
        {
            throw new OtsRuntimeException(exception);
        }
    }

    /**
     * Returns the run information as JSON: commit, seed, time of the run and all options with their values.
     * @return run information as JSON
     */
    private String runJson()
    {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"script\": \"").append(getClass().getName()).append("\",\n");
        json.append("  \"commit\": \"").append(escape(commit())).append("\",\n");
        json.append("  \"seed\": ").append(getSeed()).append(",\n");
        json.append("  \"time\": \"").append(ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                .append("\",\n");
        json.append("  \"options\": {\n");
        Iterator<OptionSpec> options = this.commandLine.getCommandSpec().options().iterator();
        while (options.hasNext())
        {
            OptionSpec option = options.next();
            json.append("    \"").append(escape(option.longestName())).append("\": \"").append(escape(optionValue(option)))
                    .append('"').append(options.hasNext() ? ",\n" : "\n");
        }
        json.append("  }\n");
        json.append("}\n");
        return json.toString();
    }

    /**
     * Returns the value of an option as given on the command line, or else its default value, as text. The text is used rather
     * than the converted value, since the latter has no readable text form for all options (e.g. synchronization).
     * @param option option
     * @return value of the option as text, empty if the option has no value
     */
    private String optionValue(final OptionSpec option)
    {
        if (!option.originalStringValues().isEmpty())
        {
            return String.join("|", option.originalStringValues());
        }
        String defaultValue = null;
        if (this.commandLine.getDefaultValueProvider() != null)
        {
            try
            {
                defaultValue = this.commandLine.getDefaultValueProvider().defaultValue(option);
            }
            catch (Exception exception)
            {
                throw new OtsRuntimeException(exception);
            }
        }
        if (defaultValue == null)
        {
            defaultValue = option.defaultValue();
        }
        return defaultValue == null ? "" : defaultValue;
    }

    /**
     * Returns the commit of the working directory from git, with a suffix {@code -dirty} if there are uncommitted changes.
     * @return commit of the working directory, or {@code unknown} if git is not available
     */
    private static String commit()
    {
        Optional<String> hash = git("rev-parse", "HEAD");
        if (hash.isEmpty())
        {
            return "unknown";
        }
        Optional<String> status = git("status", "--porcelain", "--untracked-files=no");
        return hash.get() + (status.isPresent() && !status.get().isEmpty() ? "-dirty" : "");
    }

    /**
     * Runs git with the arguments and returns its output.
     * @param args git arguments
     * @return output, empty if git failed
     */
    private static Optional<String> git(final String... args)
    {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(Arrays.asList(args));
        try
        {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            String out;
            try (InputStreamReader reader = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))
            {
                StringBuilder builder = new StringBuilder();
                char[] buffer = new char[1024];
                int n;
                while ((n = reader.read(buffer)) > 0)
                {
                    builder.append(buffer, 0, n);
                }
                out = builder.toString().trim();
            }
            return process.waitFor() == 0 ? Optional.of(out) : Optional.empty();
        }
        catch (IOException exception)
        {
            return Optional.empty();
        }
        catch (InterruptedException exception)
        {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /**
     * Escapes a string for JSON.
     * @param str string
     * @return escaped string
     */
    private static String escape(final String str)
    {
        return str.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    /**
     * Distribution that scales the values of another distribution by a constant factor.
     */
    static class ScaledDistribution extends DistContinuous
    {
        /** Underlying distribution. */
        private final DistContinuous distribution;

        /** Factor. */
        private final double factor;

        /**
         * Constructor.
         * @param distribution underlying distribution
         * @param factor factor
         */
        ScaledDistribution(final DistContinuous distribution, final double factor)
        {
            super(distribution.getStream());
            this.distribution = distribution;
            this.factor = factor;
        }

        @Override
        public double draw()
        {
            return this.distribution.draw() * this.factor;
        }

        @Override
        public double getProbabilityDensity(final double x)
        {
            return this.distribution.getProbabilityDensity(x / this.factor) / this.factor;
        }
    }

    /**
     * Log filter that counts the error message of {@code SimpleOperationalPlan} on a negative infinite acceleration per minute
     * of simulation time, and drops it from the log. All other messages pass.
     */
    class NegativeInfiniteAccelerationFilter extends Filter<ILoggingEvent>
    {
        /** Message of {@code SimpleOperationalPlan.checkAcceleration()}. */
        static final String MESSAGE = "Model has calculated a negative infinite or negative max value acceleration.";

        /** Last event counted, such that an event that passes several appenders is counted once. */
        private ILoggingEvent lastEvent;

        @Override
        public FilterReply decide(final ILoggingEvent event)
        {
            if (!MESSAGE.equals(event.getMessage()))
            {
                return FilterReply.NEUTRAL;
            }
            if (event != this.lastEvent)
            {
                this.lastEvent = event;
                int minute =
                        getSimulator() == null ? 0 : (int) (getSimulator().getSimulatorTime().si / AGGREGATION_PERIOD.si);
                OnRampMergeStudy.this.negativeInfiniteAccelerations.merge(minute, 1, Integer::sum);
            }
            return FilterReply.DENY;
        }
    }

    /**
     * Adds the filter on negative infinite accelerations to all appenders of the log.
     */
    private void filterNegativeInfiniteAccelerations()
    {
        Logger.ots(); // assures the appenders of the OTS logger exist
        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext context)
        {
            NegativeInfiniteAccelerationFilter filter = new NegativeInfiniteAccelerationFilter();
            filter.start();
            for (ch.qos.logback.classic.Logger logger : context.getLoggerList())
            {
                Iterator<Appender<ILoggingEvent>> appenders = logger.iteratorForAppenders();
                while (appenders.hasNext())
                {
                    appenders.next().addFilter(filter);
                }
            }
        }
    }

    /**
     * Follower id in trajectory information: the first follower on the current lane.
     */
    static class FollowerId extends ExtendedDataString<GtuDataRoad>
    {
        /**
         * Constructor.
         */
        FollowerId()
        {
            super("followerId", "Id of the following GTU");
        }

        @Override
        public Optional<String> getValue(final GtuDataRoad gtu)
        {
            Optional<NeighborsPerception> neighbors =
                    gtu.getGtu().getTacticalPlanner().getPerception().getPerceptionCategoryOptional(NeighborsPerception.TYPE);
            Throw.when(neighbors.isEmpty(), IllegalStateException.class,
                    "Follower id can only be stored in trajectories if the GTU's have NeighborsPerception.");
            Iterator<LaneBasedGtu> it = neighbors.get().getFollowers(RelativeLane.CURRENT, Reachability.REACHABLE).underlying();
            return Optional.of(it.hasNext() ? it.next().getId() : "");
        }
    }

}

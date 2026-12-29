package com.example.easygraph.data.local;

import com.example.easygraph.data.model.ForecastDay;
import com.example.easygraph.data.model.MlPrediction;
import com.example.easygraph.data.model.SensorReading;
import com.example.easygraph.data.model.TrafficAlert;
import com.example.easygraph.data.parser.NodeEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Recent history of every variable, kept in memory and shared by all screens.
 * It is not saved to disk. Use it only from the main thread.
 */
public class ReadingStore {

    private static final int MAX_PER_SERIES = 200; // spec: bounded window
    private static final ReadingStore INSTANCE = new ReadingStore();

    private final Map<String, List<SensorReading>> series = new HashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private long version; // grows with every change: a card redraws only when it changed

    private static final long STALE_AFTER_MS = 2 * 60 * 1000L;
    private static final long SAVING_STALE_AFTER_MS = 12 * 60 * 1000L; // deep sleep

    // Latest state of each node
    private String waterState;          // node 1, null = unknown
    private String heartbeat;           // node 1, null = unknown
    private Boolean node2Online;        // null = unknown
    private boolean node2EnergySaving;
    private boolean node2ModeKnown;     // cmd/modo received at least once
    private final Map<Integer, Long> lastData = new HashMap<>();

    private List<ForecastDay> forecast = new ArrayList<>();
    private long forecastTime;          // 0 = never received

    private static final int MAX_ALERTS = 30;
    private final List<TrafficAlert> alerts = new ArrayList<>(); // newest first
    private Map<String, Integer> trafficSummary = new LinkedHashMap<>();
    private final List<TrafficAlert> incidentList = new ArrayList<>(); // trafico/lista

    private MlPrediction prediction;    // null = never received
    private long predictionTime;

    private ReadingStore() {}

    public static ReadingStore get() {
        return INSTANCE;
    }

    public void add(SensorReading reading) {
        String key = reading.getNode() + "/" + reading.getVariable();
        List<SensorReading> list = series.get(key);
        if (list == null) {
            list = new ArrayList<>();
            series.put(key, list);
        }
        list.add(reading);
        if (list.size() > MAX_PER_SERIES) {
            list.remove(0);
        }
        lastData.put(reading.getNode(), reading.getTimestamp());
        notifyListeners();
    }

    /**
     * Stores what a parser found in one message. timestamp = arrival time of the message, so
     * a value restored from the cache keeps its real age. Same rules as the main screen.
     */
    public void apply(List<NodeEvent> events, long timestamp) {
        for (NodeEvent event : events) {
            if (event instanceof NodeEvent.Reading) {
                add(((NodeEvent.Reading) event).reading);
            } else if (event instanceof NodeEvent.Status) {
                setNode2Online(((NodeEvent.Status) event).status.isOnline());
            } else if (event instanceof NodeEvent.PowerMode) {
                setNode2EnergySaving(((NodeEvent.PowerMode) event).energySaving);
            } else if (event instanceof NodeEvent.Ml) {
                setPrediction(((NodeEvent.Ml) event).prediction, timestamp);
            } else if (event instanceof NodeEvent.Forecast) {
                setForecast(((NodeEvent.Forecast) event).days, timestamp);
            } else if (event instanceof NodeEvent.Alert) {
                addAlert(((NodeEvent.Alert) event).alert);
            } else if (event instanceof NodeEvent.AlertList) {
                setIncidentList(((NodeEvent.AlertList) event).alerts);
            } else if (event instanceof NodeEvent.Summary) {
                setTrafficSummary(((NodeEvent.Summary) event).summary.getCountByType());
            }
        }
    }

    /** Changes with every new data: lets a card skip the redraw when nothing arrived. */
    public long getVersion() { return version; }

    private void notifyListeners() {
        version++;
        for (Runnable listener : new ArrayList<>(listeners)) {
            listener.run();
        }
    }

    public void setWaterState(String state) {
        waterState = state;
        lastData.put(1, System.currentTimeMillis());
        notifyListeners();
    }

    public void setHeartbeat(String detail) {
        heartbeat = detail;
        lastData.put(1, System.currentTimeMillis());
        notifyListeners();
    }

    public void setNode2Online(boolean online) {
        node2Online = online;
        notifyListeners();
    }

    public void setNode2EnergySaving(boolean saving) {
        node2EnergySaving = saving;
        node2ModeKnown = true;
        notifyListeners();
    }

    public void setForecast(List<ForecastDay> days) {
        setForecast(days, System.currentTimeMillis());
    }

    public void setForecast(List<ForecastDay> days, long timestamp) {
        forecast = new ArrayList<>(days);
        forecastTime = timestamp;
        notifyListeners();
    }

    public List<ForecastDay> getForecast() { return forecast; }
    public long getForecastTime() { return forecastTime; }

    /** Level 0 means "no incidents": the list is emptied. */
    public void addAlert(TrafficAlert alert) {
        if (alert.getLevel() <= 0) {
            alerts.clear();
        } else {
            // the broker may deliver the same incident again: move it to the top
            for (int i = alerts.size() - 1; i >= 0; i--) {
                if (alerts.get(i).getText().equals(alert.getText())
                        && alerts.get(i).getRoad().equals(alert.getRoad())) {
                    alerts.remove(i);
                }
            }
            alerts.add(0, alert);
            if (alerts.size() > MAX_ALERTS) {
                alerts.remove(alerts.size() - 1);
            }
        }
        notifyListeners();
    }

    /** A complete list (trafico/lista) replaces the previous one; empty means none. */
    public void setIncidentList(List<TrafficAlert> list) {
        incidentList.clear();
        for (TrafficAlert alert : list) {
            if (incidentList.size() < MAX_ALERTS) {
                incidentList.add(alert);
            }
        }
        notifyListeners();
    }

    public List<TrafficAlert> getIncidentList() { return new ArrayList<>(incidentList); }

    public void setTrafficSummary(Map<String, Integer> counts) {
        trafficSummary = new LinkedHashMap<>(counts);
        notifyListeners();
    }

    public List<TrafficAlert> getAlerts() { return new ArrayList<>(alerts); }
    public Map<String, Integer> getTrafficSummary() { return trafficSummary; }

    public void setPrediction(MlPrediction value) {
        setPrediction(value, System.currentTimeMillis());
    }

    public void setPrediction(MlPrediction value, long timestamp) {
        prediction = value;
        predictionTime = timestamp;
        notifyListeners();
    }

    public MlPrediction getPrediction() { return prediction; }
    public long getPredictionTime() { return predictionTime; }

    public String getWaterState() { return waterState; }
    public String getHeartbeat() { return heartbeat; }
    public Boolean getNode2Online() { return node2Online; }
    public boolean isNode2EnergySaving() { return node2EnergySaving; }
    public boolean isNode2ModeKnown() { return node2ModeKnown; }

    /** Time of the last data of the node, or 0 if there is none. */
    public long getLastData(int nodeId) {
        Long time = lastData.get(nodeId);
        return time == null ? 0 : time;
    }

    /** Same rule as the main screen (step 24). */
    public boolean isStale(int nodeId, long timestamp) {
        boolean saving = nodeId == 2 && node2EnergySaving;
        if (nodeId == 2 && !saving && Boolean.FALSE.equals(node2Online)) {
            return true;
        }
        long limit = saving ? SAVING_STALE_AFTER_MS : STALE_AFTER_MS;
        return System.currentTimeMillis() - timestamp > limit;
    }

    /** Readings of one variable, oldest first (a copy). */
    public List<SensorReading> history(int nodeId, String variable) {
        List<SensorReading> list = series.get(nodeId + "/" + variable);
        return list == null ? new ArrayList<>() : new ArrayList<>(list);
    }

    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }
}

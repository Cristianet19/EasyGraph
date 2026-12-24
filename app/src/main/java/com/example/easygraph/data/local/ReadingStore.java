package com.example.easygraph.data.local;

import com.example.easygraph.data.model.ForecastDay;
import com.example.easygraph.data.model.MlPrediction;
import com.example.easygraph.data.model.SensorReading;
import com.example.easygraph.data.model.TrafficAlert;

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

    private static final long STALE_AFTER_MS = 2 * 60 * 1000L;
    private static final long SAVING_STALE_AFTER_MS = 12 * 60 * 1000L; // deep sleep

    // Latest state of each node
    private String waterState;          // node 1, null = unknown
    private String heartbeat;           // node 1, null = unknown
    private Boolean node2Online;        // null = unknown
    private boolean node2EnergySaving;
    private final Map<Integer, Long> lastData = new HashMap<>();

    private List<ForecastDay> forecast = new ArrayList<>();
    private long forecastTime;          // 0 = never received

    private static final int MAX_ALERTS = 30;
    private final List<TrafficAlert> alerts = new ArrayList<>(); // newest first
    private Map<String, Integer> trafficSummary = new LinkedHashMap<>();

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

    private void notifyListeners() {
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
        notifyListeners();
    }

    public void setForecast(List<ForecastDay> days) {
        forecast = new ArrayList<>(days);
        forecastTime = System.currentTimeMillis();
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

    public void setTrafficSummary(Map<String, Integer> counts) {
        trafficSummary = new LinkedHashMap<>(counts);
        notifyListeners();
    }

    public List<TrafficAlert> getAlerts() { return new ArrayList<>(alerts); }
    public Map<String, Integer> getTrafficSummary() { return trafficSummary; }

    public void setPrediction(MlPrediction value) {
        prediction = value;
        predictionTime = System.currentTimeMillis();
        notifyListeners();
    }

    public MlPrediction getPrediction() { return prediction; }
    public long getPredictionTime() { return predictionTime; }

    public String getWaterState() { return waterState; }
    public String getHeartbeat() { return heartbeat; }
    public Boolean getNode2Online() { return node2Online; }
    public boolean isNode2EnergySaving() { return node2EnergySaving; }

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

package com.example.easygraph.data.model;

/** A topic chosen for a dashboard: which device and which topic. */
public class TopicRef {

    private final int deviceId;
    private final String topic;

    public TopicRef(int deviceId, String topic) {
        this.deviceId = deviceId;
        this.topic = topic;
    }

    public int getDeviceId() { return deviceId; }
    public String getTopic() { return topic; }

    public boolean matches(int otherDeviceId, String otherTopic) {
        return deviceId == otherDeviceId && topic.equals(otherTopic);
    }
}

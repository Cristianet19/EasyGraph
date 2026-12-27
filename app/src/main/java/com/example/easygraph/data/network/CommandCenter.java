package com.example.easygraph.data.network;

import com.example.easygraph.data.parser.MeteoRoadParser;

/**
 * Lets any screen send commands through the MQTT connections
 * owned by MainActivity. Use it only from the main thread.
 */
public class CommandCenter {

    private static final CommandCenter INSTANCE = new CommandCenter();

    private MqttRepository node1Repository;
    private String node1CommandTopic;
    private MqttRepository node2Repository;

    private CommandCenter() {}

    public static CommandCenter get() {
        return INSTANCE;
    }

    public void setNode1(MqttRepository repository, String commandTopic) {
        node1Repository = repository;
        node1CommandTopic = commandTopic;
    }

    public void setNode2(MqttRepository repository) {
        node2Repository = repository;
    }

    public void clearNode1() {
        node1Repository = null;
        node1CommandTopic = null;
    }

    public void clearNode2() {
        node2Repository = null;
    }

    /** Returns false if node 1 is not connected. */
    public boolean sendNode1(String command) {
        if (!isConnected(node1Repository)) {
            return false;
        }
        node1Repository.publish(node1CommandTopic, command);
        return true;
    }

    /** subTopic is relative to the MeteoRoad prefix, e.g. "cmd/modo". */
    public boolean sendNode2(String subTopic, String value, boolean retain) {
        if (!isConnected(node2Repository)) {
            return false;
        }
        node2Repository.publish(MeteoRoadParser.PREFIX + subTopic, value, retain);
        return true;
    }

    private static boolean isConnected(MqttRepository repository) {
        return repository != null && repository.getConnectionState().getValue()
                == MqttRepository.ConnectionState.CONNECTED;
    }
}

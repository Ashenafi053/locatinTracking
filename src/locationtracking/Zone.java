package locationtracking;

import java.util.*;

/**
 * A node of the hierarchical location service.
 * A leaf Zone is a physical network (where devices actually attach).
 * An inner Zone is a directory node (region / country) that stores
 * pointers: deviceName -> child zone that currently contains the device.
 */
public class Zone {
    final String name;
    final Zone parent;
    final List<Zone> children = new ArrayList<>();

    // Hierarchical location service: device -> child zone containing it
    final Map<String, Zone> pointers = new HashMap<>();

    // Leaf (network) data
    final Set<String> devices = new LinkedHashSet<>();          // devices attached here now
    final Map<String, String> forwarding = new HashMap<>();     // forwarding pointers: device -> next network

    // Home agent data (used when this network is a device's HOME network)
    final Map<String, String> homeRecords = new HashMap<>();    // device -> current network (care-of)

    volatile boolean online = true;                              // false when the process behind it is down

    public Zone(String name, Zone parent) {
        this.name = name;
        this.parent = parent;
        if (parent != null) parent.children.add(this);
    }

    public boolean isLeaf() { return children.isEmpty(); }

    public String path() {
        return parent == null ? name : parent.path() + "/" + name;
    }

    @Override
    public String toString() { return name; }
}

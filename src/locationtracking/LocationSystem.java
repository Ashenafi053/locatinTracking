package locationtracking;

import java.util.*;

/**
 * Distributed location tracking simulation.
 * Implements: device registration, movement, forwarding pointers,
 * home agent, hierarchical location service, broadcast / multicast.
 * A "contact" below means one network or directory node being asked.
 */
public class LocationSystem implements LocationApi {

    private final Zone root = new Zone("World", null);
    private final Map<String, Zone> networks = new LinkedHashMap<>();   // lower-case name -> leaf zone
    private final Map<String, Zone> zones = new LinkedHashMap<>();      // every zone by lower-case name
    private final Map<String, Device> devices = new LinkedHashMap<>();  // lower-case name -> device
    private boolean shortcut = true;                                    // compress forwarding chains

    private final List<String> lastPath = new ArrayList<>();           // nodes contacted by the last lookup

    public Zone getRoot() { return root; }
    public Collection<Device> allDevices() { return devices.values(); }
    public List<String> getLastPath() { return new ArrayList<>(lastPath); }
    public void setShortcut(boolean on) { shortcut = on; }
    public String displayName(String k) {
        Device d = devices.get(k);
        return d == null ? k : d.name;
    }

    public void refreshState() { }
    public LocationApi reset() { return new LocationSystem(); }
    public String statusText() { return null; }
    public List<String> groupNames() { return Arrays.asList("Africa", "Europe", "World"); }

    public LocationSystem() {
        zones.put("world", root);
        Zone africa = addZone("Africa", root);
        Zone europe = addZone("Europe", root);
        addNetwork("Ambo-Net", africa);
        addNetwork("Addis-Net", africa);
        addNetwork("Nairobi-Net", africa);
        addNetwork("Berlin-Net", europe);
        addNetwork("London-Net", europe);
    }

    private Zone addZone(String name, Zone parent) {
        Zone z = new Zone(name, parent);
        zones.put(name.toLowerCase(), z);
        return z;
    }

    private void addNetwork(String name, Zone parent) {
        Zone z = addZone(name, parent);
        networks.put(name.toLowerCase(), z);
    }

    private static String key(String s) { return s.trim().toLowerCase(); }

    public Zone network(String name) { return networks.get(key(name)); }

    public List<String> networkNames() {
        List<String> l = new ArrayList<>();
        for (Zone z : networks.values()) l.add(z.name);
        return l;
    }

    public boolean toggleShortcut() { shortcut = !shortcut; return shortcut; }

    private Zone mustNetwork(String name) {
        Zone z = network(name);
        if (z == null) throw new IllegalArgumentException("Unknown network: " + name + " (choose one of " + networkNames() + ")");
        return z;
    }

    private Device mustDevice(String name) {
        Device d = devices.get(key(name));
        if (d == null) throw new IllegalArgumentException("Unknown device: " + name);
        return d;
    }

    // ---------------------------------------------------------------- hierarchy pointers

    private void installPointers(String k, Zone leaf) {
        for (Zone z = leaf; z.parent != null; z = z.parent) z.parent.pointers.put(k, z);
    }

    private void removePointers(String k, Zone leaf) {
        for (Zone z = leaf.parent; z != null; z = z.parent) z.pointers.remove(k);
    }

    // ---------------------------------------------------------------- registration and movement

    public void register(String name, String address, String homeNet) {
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Device name is required.");
        if (address == null || address.trim().isEmpty()) throw new IllegalArgumentException("Device address is required.");
        if (devices.containsKey(key(name))) throw new IllegalArgumentException("Name already registered: " + name);
        for (Device d : devices.values())
            if (d.address.equalsIgnoreCase(address.trim()))
                throw new IllegalArgumentException("Address already used by " + d.name);
        Zone home = mustNetwork(homeNet);
        Device d = new Device(name.trim(), address.trim(), home.name);
        devices.put(key(name), d);
        home.devices.add(key(name));
        home.homeRecords.put(key(name), home.name);      // home agent record
        installPointers(key(name), home);
        System.out.println("Registered " + d);
        System.out.println("  Home agent at " + home.name + " now records: " + d.name + " -> " + home.name);
        System.out.println("  Hierarchy path: " + home.path());
    }

    public void move(String name, String destNet) {
        Device d = mustDevice(name);
        Zone dest = mustNetwork(destNet);
        String k = key(d.name);
        Zone old = network(d.currentNetwork);
        if (old == dest) throw new IllegalArgumentException(d.name + " is already in " + dest.name);

        old.devices.remove(k);
        old.forwarding.put(k, dest.name);                 // forwarding pointer left behind
        dest.forwarding.remove(k);                        // device is here again, no pointer needed
        dest.devices.add(k);

        removePointers(k, old);                           // hierarchical location service
        installPointers(k, dest);

        Zone home = network(d.homeNetwork);               // home agent update
        home.homeRecords.put(k, dest.name);

        d.currentNetwork = dest.name;
        System.out.println(d.name + " moved " + old.name + " -> " + dest.name);
        System.out.println("  Forwarding pointer left at " + old.name + " -> " + dest.name);
        System.out.println("  Home agent (" + home.name + ") updated: " + d.name + " -> " + dest.name);
        System.out.println("  Hierarchy updated: " + dest.path());
    }

    // ---------------------------------------------------------------- lookups

    /** 1. Follow forwarding pointers starting from the device's old network. */
    public void lookupForwarding(String name, String startNet) {
        Device d = mustDevice(name);
        Zone z = mustNetwork(startNet);
        String k = key(d.name);
        System.out.println("Forwarding-pointer lookup for " + d.name + " starting at " + z.name);
        List<Zone> visited = new ArrayList<>();
        int contacts = 0;
        lastPath.clear();
        while (true) {
            contacts++;
            lastPath.add(z.name);
            if (z.devices.contains(k)) {
                System.out.println("  [" + z.name + "] FOUND " + d.name + " (" + d.address + ")");
                break;
            }
            String next = z.forwarding.get(k);
            if (next == null) {
                System.out.println("  [" + z.name + "] no record and no pointer. NOT FOUND.");
                System.out.println("  Contacts: " + contacts);
                return;
            }
            System.out.println("  [" + z.name + "] not here, forwarding pointer -> " + next);
            visited.add(z);
            z = network(next);
            if (contacts > 50) { System.out.println("  Chain too long, giving up."); return; }
        }
        System.out.println("  Contacts: " + contacts);
        if (shortcut && visited.size() > 1) {
            for (Zone v : visited) v.forwarding.put(k, z.name);
            System.out.println("  Shortcut: pointers on the chain now point straight to " + z.name);
        }
    }

    /** 2. Ask the device's home agent, then contact the current network. */
    public void lookupHome(String name) {
        Device d = mustDevice(name);
        String k = key(d.name);
        Zone home = network(d.homeNetwork);
        System.out.println("Home-agent lookup for " + d.name);
        lastPath.clear();
        lastPath.add(home.name);
        System.out.println("  [" + home.name + "] home agent asked");
        String cur = home.homeRecords.get(k);
        System.out.println("  Home agent replies: current network is " + cur);
        Zone z = network(cur);
        lastPath.add(cur);
        boolean ok = z != null && z.devices.contains(k);
        System.out.println("  [" + cur + "] " + (ok ? "FOUND " + d.name + " (" + d.address + ")" : "device not there (stale record)"));
        System.out.println("  Contacts: 2");
    }

    /** 3. Go up the tree until a node knows the device, then follow pointers down. */
    public void lookupHierarchical(String name, String fromNet) {
        Device d = mustDevice(name);
        Zone z = mustNetwork(fromNet);
        String k = key(d.name);
        System.out.println("Hierarchical lookup for " + d.name + " from " + z.name);
        int contacts = 1;
        lastPath.clear();
        lastPath.add(z.name);
        System.out.println("  [" + z.name + "] asked");
        while (!z.devices.contains(k) && !z.pointers.containsKey(k)) {
            z = z.parent;
            if (z == null) { System.out.println("  Reached root without a pointer. NOT FOUND."); return; }
            contacts++;
            lastPath.add(z.name);
            System.out.println("  up   [" + z.name + "] no pointer yet");
        }
        while (!z.isLeaf()) {
            z = z.pointers.get(k);
            contacts++;
            lastPath.add(z.name);
            System.out.println("  down [" + z.name + "] pointer found");
        }
        System.out.println("  FOUND " + d.name + " at " + z.name + " (" + d.address + ")");
        System.out.println("  Contacts: " + contacts);
    }

    /** 4a. Ask every network. */
    public void broadcast(String name) {
        Device d = mustDevice(name);
        String k = key(d.name);
        lastPath.clear();
        System.out.println("Broadcast: \"who has " + d.name + "?\" sent to all networks");
        String foundAt = null;
        int contacts = 0;
        for (Zone z : networks.values()) {
            contacts++;
            lastPath.add(z.name);
            boolean has = z.devices.contains(k);
            System.out.println("  [" + z.name + "] " + (has ? "YES, I have it" : "no"));
            if (has) foundAt = z.name;
        }
        System.out.println(foundAt != null ? "  FOUND at " + foundAt : "  NOT FOUND");
        System.out.println("  Contacts: " + contacts);
    }

    /** 4b. Ask only the networks inside one group (zone), e.g. Africa. */
    public void multicast(String name, String group) {
        Device d = mustDevice(name);
        Zone g = zones.get(key(group));
        if (g == null) throw new IllegalArgumentException("Unknown group: " + group + " (try Africa, Europe or World)");
        String k = key(d.name);
        List<Zone> members = new ArrayList<>();
        collectLeaves(g, members);
        lastPath.clear();
        System.out.println("Multicast to group " + g.name + ": \"who has " + d.name + "?\"");
        String foundAt = null;
        for (Zone z : members) {
            lastPath.add(z.name);
            boolean has = z.devices.contains(k);
            System.out.println("  [" + z.name + "] " + (has ? "YES, I have it" : "no"));
            if (has) foundAt = z.name;
        }
        System.out.println(foundAt != null ? "  FOUND at " + foundAt : "  NOT FOUND in group " + g.name);
        System.out.println("  Contacts: " + members.size());
    }

    private void collectLeaves(Zone z, List<Zone> out) {
        if (z.isLeaf()) out.add(z);
        else for (Zone c : z.children) collectLeaves(c, out);
    }

    // ---------------------------------------------------------------- display

    public void showTree() {
        System.out.println("Location hierarchy:");
        printZone(root, "");
        System.out.println("Devices:");
        if (devices.isEmpty()) System.out.println("  (none)");
        for (Device d : devices.values()) System.out.println("  " + d);
    }

    private void printZone(Zone z, String indent) {
        StringBuilder sb = new StringBuilder(indent + z.name);
        if (z.isLeaf()) {
            if (!z.devices.isEmpty()) sb.append("   devices: ").append(z.devices);
            if (!z.forwarding.isEmpty()) sb.append("   forwarding: ").append(z.forwarding);
            if (!z.homeRecords.isEmpty()) sb.append("   home agent: ").append(z.homeRecords);
        } else if (!z.pointers.isEmpty()) {
            Map<String, String> p = new LinkedHashMap<>();
            for (Map.Entry<String, Zone> e : z.pointers.entrySet()) p.put(e.getKey(), e.getValue().name);
            sb.append("   pointers: ").append(p);
        }
        System.out.println(sb);
        for (Zone c : z.children) printZone(c, indent + "    ");
    }

    // ---------------------------------------------------------------- scripted demo

    public static void demo() {
        LocationSystem s = new LocationSystem();
        String lap = "laptop-abebe";
        System.out.println("=== 1. Register two devices ===");
        s.register(lap, "10.0.0.5", "Ambo-Net");
        s.register("phone-sara", "10.0.0.9", "Nairobi-Net");
        System.out.println("\n=== 2. The laptop moves Ambo -> Addis -> Berlin ===");
        s.move(lap, "Addis-Net");
        s.move(lap, "Berlin-Net");
        System.out.println("\n=== 3. State of the system ===");
        s.showTree();
        System.out.println("\n=== 4. Forwarding pointers (client at Ambo-Net) ===");
        s.lookupForwarding(lap, "Ambo-Net");
        System.out.println("\n=== 5. Home agent ===");
        s.lookupHome(lap);
        System.out.println("\n=== 6. Hierarchical location service (client at Ambo-Net) ===");
        s.lookupHierarchical(lap, "Ambo-Net");
        System.out.println("\n=== 7. Broadcast ===");
        s.broadcast(lap);
        System.out.println("\n=== 8. Multicast to Africa (miss) and Europe (hit) ===");
        s.multicast(lap, "Africa");
        s.multicast(lap, "Europe");
    }
}

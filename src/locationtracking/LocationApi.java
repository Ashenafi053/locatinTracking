package locationtracking;

import java.util.*;

/** What the GUI needs. Implemented by the local simulation and by the networked system. */
public interface LocationApi {
    void register(String name, String address, String homeNet);
    void move(String name, String destNet);
    void lookupForwarding(String name, String startNet);
    void lookupHome(String name);
    void lookupHierarchical(String name, String fromNet);
    void broadcast(String name);
    void multicast(String name, String group);

    List<String> getLastPath();
    Zone getRoot();
    Zone network(String name);
    List<String> networkNames();
    List<String> groupNames();
    Collection<Device> allDevices();
    String displayName(String key);
    void setShortcut(boolean on);

    /** Re-reads the state from the processes (no-op for the local simulation). */
    void refreshState();
    /** Starts from an empty system. May return a new object. */
    LocationApi reset();
    /** Extra text for the header, or null. */
    String statusText();
}

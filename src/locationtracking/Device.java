
package locationtracking;

/** A computer or mobile device with a unique name and address. */
public class Device {
    final String name;      // unique name (e.g. "laptop-abebe")
    final String address;   // unique address (e.g. "10.0.0.5" or a MAC address)
    final String homeNetwork;
    String currentNetwork;

    public Device(String name, String address, String homeNetwork) {
        this.name = name;
        this.address = address;
        this.homeNetwork = homeNetwork;
        this.currentNetwork = homeNetwork;
    }

    @Override
    public String toString() {
        return name + " [" + address + "] home=" + homeNetwork + " now=" + currentNetwork;
    }
}
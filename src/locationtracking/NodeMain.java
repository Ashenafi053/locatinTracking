package locationtracking;

/**
 * Starts ONE process of the distributed system.
 * Usage:  NodeMain <name> [topology-file]        e.g.  NodeMain Ambo-Net
 * The name must appear in topology.txt (a home agent, a region or a network node).
 */
public class NodeMain {
    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.out.println("Usage: NodeMain <name> [topology-file]");
            return;
        }
        Topology topo = Topology.loadOrCreate(args.length > 1 ? args[1] : "topology.txt");
        Topology.Entry e = topo.get(args[0]);
        if (e == null) {
            System.out.println("Unknown name: " + args[0] + " (see " + topo.path + ")");
            return;
        }
        if (e.isHome()) new HomeAgentServer(topo, e).start();
        else if (e.isRegion()) new RegionServer(topo, e).start();
        else {
            NodeServer n = new NodeServer(topo, e);
            n.start();
            new Udp.Responder(n, topo, e).start();
        }
    }
}

package com.p2p.model;

import java.net.InetAddress;
import java.util.Objects;

/**
 * Represents a peer in the P2P network
 */
public class Peer {
    private InetAddress address;
    private int port;
    private String name;
    private long lastSeen;

    public Peer(InetAddress address, int port) {
        this.address = address;
        this.port = port;
        this.name = address.getHostAddress() + ":" + port;
        this.lastSeen = System.currentTimeMillis();
    }

    public Peer(InetAddress address, int port, String name) {
        this.address = address;
        this.port = port;
        this.name = name;
        this.lastSeen = System.currentTimeMillis();
    }

    public InetAddress getAddress() {
        return address;
    }

    public void setAddress(InetAddress address) {
        this.address = address;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getLastSeen() {
        return lastSeen;
    }

    public void updateLastSeen() {
        this.lastSeen = System.currentTimeMillis();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Peer peer = (Peer) o;
        return port == peer.port && Objects.equals(address, peer.address);
    }

    @Override
    public int hashCode() {
        return Objects.hash(address, port);
    }

    @Override
    public String toString() {
        return "Peer{" +
                "address=" + address.getHostAddress() +
                ", port=" + port +
                ", name='" + name + '\'' +
                ", lastSeen=" + lastSeen +
                '}';
    }
}


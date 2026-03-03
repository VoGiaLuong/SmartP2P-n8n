package com.p2p.network;

import com.p2p.model.FileInfo;
import com.p2p.util.JsonUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * UDP packet format and serialization
 * Structure: [TYPE(1 byte)][SESSION_ID(16 bytes)][CHUNK_INDEX(4 bytes)][PAYLOAD(variable)]
 */
public class Packet {
    private static final Logger logger = LogManager.getLogger(Packet.class);

    // Packet types
    public static final byte TYPE_DISCOVERY = 0x01;
    public static final byte TYPE_METADATA = 0x10;
    public static final byte TYPE_METADATA_ACK = 0x11;
    public static final byte TYPE_DATA = 0x20;
    public static final byte TYPE_DATA_ACK = 0x21;
    public static final byte TYPE_COMPLETE = 0x30;
    public static final byte TYPE_COMPLETE_ACK = 0x31;
    public static final byte TYPE_ERROR = (byte) 0xFF;

    private byte type;
    private String sessionId;
    private int chunkIndex;
    private byte[] payload;

    public Packet() {
    }

    public Packet(byte type, String sessionId, byte[] payload) {
        this.type = type;
        this.sessionId = sessionId != null ? sessionId : UUID.randomUUID().toString();
        this.chunkIndex = -1;
        this.payload = payload;
    }

    public Packet(byte type, String sessionId, int chunkIndex, byte[] payload) {
        this.type = type;
        this.sessionId = sessionId != null ? sessionId : UUID.randomUUID().toString();
        this.chunkIndex = chunkIndex;
        this.payload = payload;
    }

    /**
     * Serialize packet to byte array
     */
    public byte[] serialize() {
        int sessionIdBytes = sessionId.getBytes(StandardCharsets.UTF_8).length;
        int payloadLength = payload != null ? payload.length : 0;
        
        // Header: TYPE(1) + SESSION_ID_LENGTH(4) + SESSION_ID(variable) + CHUNK_INDEX(4) + PAYLOAD_LENGTH(4) + PAYLOAD(variable)
        int totalLength = 1 + 4 + sessionIdBytes + 4 + 4 + payloadLength;
        
        ByteBuffer buffer = ByteBuffer.allocate(totalLength);
        buffer.put(type);
        buffer.putInt(sessionIdBytes);
        buffer.put(sessionId.getBytes(StandardCharsets.UTF_8));
        buffer.putInt(chunkIndex);
        buffer.putInt(payloadLength);
        if (payload != null && payloadLength > 0) {
            buffer.put(payload);
        }
        
        return buffer.array();
    }

    /**
     * Deserialize byte array to packet
     */
    public static Packet deserialize(byte[] data) {
        if (data == null || data.length < 13) { // Minimum size: 1 + 4 + 0 + 4 + 4
            logger.warn("Invalid packet data: too short");
            return null;
        }
        
        try {
            ByteBuffer buffer = ByteBuffer.wrap(data);
            
            byte type = buffer.get();
            int sessionIdLength = buffer.getInt();
            
            // Validate sessionIdLength
            if (sessionIdLength < 0 || sessionIdLength > 1024 || buffer.remaining() < sessionIdLength + 8) {
                logger.warn("Invalid session ID length: {}", sessionIdLength);
                return null;
            }
            
            byte[] sessionIdBytes = new byte[sessionIdLength];
            buffer.get(sessionIdBytes);
            String sessionId = new String(sessionIdBytes, StandardCharsets.UTF_8);
            int chunkIndex = buffer.getInt();
            int payloadLength = buffer.getInt();
            
            // Validate payloadLength
            if (payloadLength < 0 || payloadLength > 65507 || buffer.remaining() < payloadLength) {
                logger.warn("Invalid payload length: {}", payloadLength);
                return null;
            }
            
            byte[] payload = null;
            if (payloadLength > 0) {
                payload = new byte[payloadLength];
                buffer.get(payload);
            }
            
            Packet packet = new Packet(type, sessionId, chunkIndex, payload);
            return packet;
        } catch (Exception e) {
            logger.error("Error deserializing packet", e);
            return null;
        }
    }

    /**
     * Create DISCOVERY packet
     */
    public static Packet createDiscoveryPacket(String peerInfo) {
        byte[] payload = peerInfo != null ? peerInfo.getBytes(StandardCharsets.UTF_8) : new byte[0];
        return new Packet(TYPE_DISCOVERY, null, payload);
    }

    /**
     * Create METADATA packet
     */
    public static Packet createMetadataPacket(String sessionId, FileInfo fileInfo) {
        String json = JsonUtil.toJson(fileInfo);
        byte[] payload = json.getBytes(StandardCharsets.UTF_8);
        return new Packet(TYPE_METADATA, sessionId, payload);
    }

    /**
     * Create METADATA_ACK packet
     */
    public static Packet createMetadataAck(String sessionId) {
        return new Packet(TYPE_METADATA_ACK, sessionId, new byte[0]);
    }

    /**
     * Create DATA packet
     */
    public static Packet createDataPacket(String sessionId, int chunkIndex, byte[] chunkData) {
        return new Packet(TYPE_DATA, sessionId, chunkIndex, chunkData);
    }

    /**
     * Create DATA_ACK packet
     */
    public static Packet createDataAck(String sessionId, int chunkIndex) {
        return new Packet(TYPE_DATA_ACK, sessionId, chunkIndex, new byte[0]);
    }

    /**
     * Create COMPLETE packet
     */
    public static Packet createCompletePacket(String sessionId, String checksum) {
        byte[] payload = checksum != null ? checksum.getBytes(StandardCharsets.UTF_8) : new byte[0];
        return new Packet(TYPE_COMPLETE, sessionId, payload);
    }

    /**
     * Create COMPLETE_ACK packet
     */
    public static Packet createCompleteAck(String sessionId) {
        return new Packet(TYPE_COMPLETE_ACK, sessionId, new byte[0]);
    }

    /**
     * Create ERROR packet
     */
    public static Packet createErrorPacket(String sessionId, String errorMessage) {
        byte[] payload = errorMessage != null ? errorMessage.getBytes(StandardCharsets.UTF_8) : new byte[0];
        return new Packet(TYPE_ERROR, sessionId, payload);
    }

    /**
     * Extract FileInfo from METADATA packet
     */
    public FileInfo extractFileInfo() {
        if (type != TYPE_METADATA || payload == null) {
            return null;
        }
        try {
            String json = new String(payload, StandardCharsets.UTF_8);
            return JsonUtil.fromJson(json, FileInfo.class);
        } catch (Exception e) {
            logger.error("Error extracting FileInfo from packet", e);
            return null;
        }
    }

    /**
     * Extract checksum from COMPLETE packet
     */
    public String extractChecksum() {
        if (type != TYPE_COMPLETE || payload == null) {
            return null;
        }
        return new String(payload, StandardCharsets.UTF_8);
    }

    /**
     * Extract error message from ERROR packet
     */
    public String extractErrorMessage() {
        if (type != TYPE_ERROR || payload == null) {
            return null;
        }
        return new String(payload, StandardCharsets.UTF_8);
    }

    // Getters and setters
    public byte getType() {
        return type;
    }

    public void setType(byte type) {
        this.type = type;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public int getChunkIndex() {
        return chunkIndex;
    }

    public void setChunkIndex(int chunkIndex) {
        this.chunkIndex = chunkIndex;
    }

    public byte[] getPayload() {
        return payload;
    }

    public void setPayload(byte[] payload) {
        this.payload = payload;
    }

    public String getTypeName() {
        switch (type) {
            case TYPE_DISCOVERY: return "DISCOVERY";
            case TYPE_METADATA: return "METADATA";
            case TYPE_METADATA_ACK: return "METADATA_ACK";
            case TYPE_DATA: return "DATA";
            case TYPE_DATA_ACK: return "DATA_ACK";
            case TYPE_COMPLETE: return "COMPLETE";
            case TYPE_COMPLETE_ACK: return "COMPLETE_ACK";
            case TYPE_ERROR: return "ERROR";
            default: return "UNKNOWN";
        }
    }

    @Override
    public String toString() {
        return "Packet{" +
                "type=" + getTypeName() +
                ", sessionId='" + sessionId + '\'' +
                ", chunkIndex=" + chunkIndex +
                ", payloadLength=" + (payload != null ? payload.length : 0) +
                '}';
    }
}


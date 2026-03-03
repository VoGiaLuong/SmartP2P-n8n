package com.p2p.util;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Logging helper utility
 */
public class LoggerUtil {
    
    /**
     * Get logger for a class
     */
    public static Logger getLogger(Class<?> clazz) {
        return LogManager.getLogger(clazz);
    }

    /**
     * Get logger by name
     */
    public static Logger getLogger(String name) {
        return LogManager.getLogger(name);
    }
}


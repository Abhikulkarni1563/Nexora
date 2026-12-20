
package com.nexora.nexora.security;

import java.net.InetAddress;
import java.net.UnknownHostException;

@FunctionalInterface
public interface DnsLookup {

    InetAddress[] resolve(String hostname)
            throws UnknownHostException;
}

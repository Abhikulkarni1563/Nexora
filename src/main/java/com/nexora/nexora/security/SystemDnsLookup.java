
package com.nexora.nexora.security;

import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;

@Component
public class SystemDnsLookup implements DnsLookup {

    @Override
    public InetAddress[] resolve(String hostname)
            throws UnknownHostException {

        return InetAddress.getAllByName(hostname);
    }
}

package com.wtsend.backend.socket;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class InstanceId {

  private final String value;

  InstanceId(@Value("${app.instance-id:}") String configured) {
    this.value = (configured == null || configured.isBlank()) ? generate() : configured;
  }

  public String value() {
    return value;
  }

  private static String generate() {
    return hostname() + "-" + UUID.randomUUID().toString().substring(0, 8);
  }

  private static String hostname() {
    String fromEnv = System.getenv("HOSTNAME");
    if (fromEnv == null || fromEnv.isBlank())
      fromEnv = System.getenv("COMPUTERNAME");
    if (fromEnv != null && !fromEnv.isBlank())
      return fromEnv;
    try {
      return InetAddress.getLocalHost().getHostName();
    } catch (UnknownHostException e) {
      return "unknown";
    }
  }
}

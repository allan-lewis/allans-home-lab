package com.allanshomelab.watchman;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** watchman: the homelab's API, gathering operations data and deciding who may see or act on it. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class WatchmanApplication {

  public static void main(String[] args) {
    SpringApplication.run(WatchmanApplication.class, args);
  }
}

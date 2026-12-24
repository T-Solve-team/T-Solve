package vn.tsolve.platform.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Share the owner and service beans with ops. The command-line runner stays in the ops profile. */
@Configuration(proxyBeanMethods = false)
@Profile("console")
public class ConsoleProvisioningConfig extends OpsProvisioningConfig {}

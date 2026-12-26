use super::models::{HostUpStatus, PublicIpStatus};

pub fn public_ip_for_host(hostname: &str, public_ip_statuses: &[PublicIpStatus]) -> String {
    public_ip_statuses
        .iter()
        .find(|status| status.instance == hostname)
        .map(|status| status.public_ip.clone())
        .unwrap_or_default()
}

pub fn hostname_from_name(name: &str) -> String {
    name.split_whitespace()
        .next()
        .unwrap_or("unknown")
        .to_lowercase()
}

pub fn persona_from_name(name: &str) -> String {
    let Some(start) = name.find('(') else {
        return String::new();
    };

    let Some(end) = name[start + 1..].find(')') else {
        return String::new();
    };

    name[start + 1..start + 1 + end].to_string()
}

pub fn ip_address_for_host(hostname: &str, up_statuses: &[HostUpStatus]) -> String {
    up_statuses
        .iter()
        .find(|status| status.instance == hostname)
        .and_then(|status| status.target.split_once(':').map(|(ip, _)| ip.to_string()))
        .unwrap_or_default()
}

pub fn friendly_name(value: &str) -> String {
    value
        .split('_')
        .filter(|part| !part.is_empty())
        .map(|part| {
            let mut chars = part.chars();

            match chars.next() {
                Some(first) => first.to_uppercase().collect::<String>() + chars.as_str(),
                None => String::new(),
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}

#[cfg(test)]
mod tests {
    use super::*;

    fn up(instance: &str, target: &str) -> HostUpStatus {
        HostUpStatus {
            instance: instance.to_string(),
            job: "node".to_string(),
            target: target.to_string(),
            timestamp: 0.0,
            up: true,
        }
    }

    #[test]
    fn hostname_is_the_lowercased_first_word() {
        assert_eq!(hostname_from_name("Pollux (Operator)"), "pollux");
        assert_eq!(hostname_from_name("  castor  "), "castor");
        assert_eq!(hostname_from_name(""), "unknown");
    }

    #[test]
    fn persona_is_the_text_in_parentheses() {
        assert_eq!(persona_from_name("Pollux (Operator)"), "Operator");
        assert_eq!(persona_from_name("Pollux"), "");
        assert_eq!(persona_from_name("Pollux (unclosed"), "");
    }

    #[test]
    fn ip_address_strips_the_port_from_the_scrape_target() {
        let statuses = [up("castor", "192.0.2.10:9100"), up("pollux", "no-port")];
        assert_eq!(ip_address_for_host("castor", &statuses), "192.0.2.10");
        assert_eq!(ip_address_for_host("pollux", &statuses), "");
        assert_eq!(ip_address_for_host("regulus", &statuses), "");
    }

    #[test]
    fn public_ip_is_looked_up_by_instance() {
        let statuses = [PublicIpStatus {
            instance: "castor".to_string(),
            target: "192.0.2.10:9102".to_string(),
            public_ip: "198.51.100.7".to_string(),
            timestamp: 0.0,
        }];
        assert_eq!(public_ip_for_host("castor", &statuses), "198.51.100.7");
        assert_eq!(public_ip_for_host("pollux", &statuses), "");
    }

    #[test]
    fn friendly_name_title_cases_underscore_separated_words() {
        assert_eq!(friendly_name("dev_checkouts_sync"), "Dev Checkouts Sync");
        assert_eq!(friendly_name("__leading_and__double"), "Leading And Double");
        assert_eq!(friendly_name(""), "");
    }
}

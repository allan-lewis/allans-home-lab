use gloo_net::http::Request;

use crate::frontend::components::summary_panel::{SummaryPanelData, SummaryPanelItem};
use crate::frontend::models::CertificateExpiry;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum CertificateState {
    Critical,
    Warning,
    Healthy,
    /// Gatus has no expiry reading.
    Unknown,
}

#[derive(Clone, Debug)]
pub struct CertificateSummary {
    pub critical_count: usize,
    pub warning_count: usize,
    pub healthy_count: usize,
    pub unknown_count: usize,
    pub total_count: usize,
    pub next_expiry_days: Option<i64>,
}

pub fn certificate_info_lines(certificates: &[CertificateExpiry]) -> Vec<String> {
    let summary = summarize_certificates(certificates);

    let line = match summary.next_expiry_days {
        Some(days) => format!(
            "{} certificates monitored, next expiry in {} days.",
            summary.total_count, days,
        ),
        None => format!("{} certificates monitored.", summary.total_count,),
    };

    vec![line]
}

pub fn certificate_status_lines(certificates: &[CertificateExpiry]) -> Vec<String> {
    let summary = summarize_certificates(certificates);

    if summary.critical_count == 0 && summary.warning_count == 0 {
        Vec::new()
    } else {
        vec![format!(
            "{} certificates critical and {} certificates warning.",
            summary.critical_count, summary.warning_count,
        )]
    }
}

pub async fn fetch_certificates() -> Vec<CertificateExpiry> {
    let mut certificates = match Request::get("/api/certificates").send().await {
        Ok(response) => response
            .json::<Vec<CertificateExpiry>>()
            .await
            .unwrap_or_default(),
        Err(_) => Vec::new(),
    };

    sort_certificates_by_expiry(&mut certificates);

    certificates
}

pub fn days_until_expiry(seconds: f64) -> i64 {
    (seconds / 86_400.0).floor() as i64
}

pub fn certificate_state(certificate: &CertificateExpiry) -> CertificateState {
    let Some(seconds) = certificate.cert_expiry_seconds else {
        return CertificateState::Unknown;
    };
    let days = days_until_expiry(seconds);

    if days <= 7 {
        CertificateState::Critical
    } else if days <= 14 {
        CertificateState::Warning
    } else {
        CertificateState::Healthy
    }
}

pub fn expiry_label(seconds: Option<f64>) -> String {
    let Some(seconds) = seconds else {
        return "Unknown".to_string();
    };
    let days = days_until_expiry(seconds);

    if days == 1 {
        "1 day".to_string()
    } else {
        format!("{days} days")
    }
}

pub fn expiry_class(certificate: &CertificateExpiry) -> &'static str {
    match certificate_state(certificate) {
        CertificateState::Critical => "status-pill down",
        CertificateState::Warning => "status-pill warning",
        CertificateState::Healthy => "status-pill up",
        CertificateState::Unknown => "status-pill unknown",
    }
}

pub fn sort_certificates_by_expiry(certificates: &mut [CertificateExpiry]) {
    // Soonest first; certificates with no reading go last.
    certificates.sort_by(|a, b| {
        match (a.cert_expiry_seconds, b.cert_expiry_seconds) {
            (Some(a), Some(b)) => a.partial_cmp(&b).unwrap_or(std::cmp::Ordering::Equal),
            (Some(_), None) => std::cmp::Ordering::Less,
            (None, Some(_)) => std::cmp::Ordering::Greater,
            (None, None) => std::cmp::Ordering::Equal,
        }
        .then_with(|| a.name.cmp(&b.name))
    });
}

pub fn summarize_certificates(certificates: &[CertificateExpiry]) -> CertificateSummary {
    let critical_count = certificates
        .iter()
        .filter(|certificate| certificate_state(certificate) == CertificateState::Critical)
        .count();

    let warning_count = certificates
        .iter()
        .filter(|certificate| certificate_state(certificate) == CertificateState::Warning)
        .count();

    let healthy_count = certificates
        .iter()
        .filter(|certificate| certificate_state(certificate) == CertificateState::Healthy)
        .count();

    let unknown_count = certificates
        .iter()
        .filter(|certificate| certificate_state(certificate) == CertificateState::Unknown)
        .count();

    let next_expiry_days = certificates
        .iter()
        .filter_map(|certificate| certificate.cert_expiry_seconds)
        .map(days_until_expiry)
        .min();

    CertificateSummary {
        critical_count,
        warning_count,
        healthy_count,
        unknown_count,
        total_count: certificates.len(),
        next_expiry_days,
    }
}

pub fn certificate_summary_panel(certificates: &[CertificateExpiry]) -> SummaryPanelData {
    let summary = summarize_certificates(certificates);

    let mut items = Vec::new();

    if summary.critical_count > 0 {
        items.push(SummaryPanelItem {
            label: "Certificates critical",
            count: summary.critical_count,
            pill_class: "status-pill down",
        });
    }

    if summary.warning_count > 0 {
        items.push(SummaryPanelItem {
            label: "Certificates warning",
            count: summary.warning_count,
            pill_class: "status-pill warning",
        });
    }

    if summary.healthy_count > 0 {
        items.push(SummaryPanelItem {
            label: "Certificates healthy",
            count: summary.healthy_count,
            pill_class: "status-pill up",
        });
    }

    if summary.unknown_count > 0 {
        items.push(SummaryPanelItem {
            label: "Certificates unknown",
            count: summary.unknown_count,
            pill_class: "status-pill unknown",
        });
    }

    SummaryPanelData {
        title: "Certificates",
        empty_message: "No certificate data found.",
        items,
    }
}

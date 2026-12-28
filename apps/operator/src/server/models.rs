use std::collections::HashMap;

use serde::{Deserialize, Serialize};

#[derive(Debug, Deserialize)]
pub struct AlertmanagerAlert {
    pub labels: HashMap<String, String>,
    pub status: AlertmanagerAlertStatus,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AlertmanagerAlertStatus {
    pub silenced_by: Vec<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AlertmanagerSilence {
    pub id: String,
    pub ends_at: String,
    pub status: AlertmanagerSilenceStatus,
}

#[derive(Debug, Deserialize)]
pub struct AlertmanagerSilenceStatus {
    pub state: String,
}

#[derive(Clone, Debug, Serialize)]
pub struct FiringAlert {
    pub key: String,
    pub alertname: String,
    pub name: String,
    pub rulegroup: String,
    pub severity: String,
    pub instance: String,
    pub timestamp: f64,
    pub silenced: bool,
    pub silence_count: usize,
    pub longest_silence_remaining_seconds: Option<f64>,
}

#[derive(Debug, Deserialize)]
pub struct PrometheusQueryResponse {
    pub data: PrometheusData,
}

#[derive(Debug, Deserialize)]
pub struct PrometheusData {
    pub result: Vec<PrometheusResult>,
}

#[derive(Debug, Deserialize)]
pub struct PrometheusResult {
    pub metric: std::collections::HashMap<String, String>,
    pub value: (f64, String),
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct User {
    pub name: String,
    pub email: String,
}

#[derive(Debug, Deserialize)]
pub struct AuthCallbackParams {
    pub code: String,
    pub state: String,
}

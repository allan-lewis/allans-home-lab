//! operator's half of the operator↔watchman contract (docs/contracts.md).
//!
//! watchman's CI keeps `apps/watchman/openapi.json` identical to what watchman
//! serves. This test reads that same file, builds sample responses from its
//! schemas, and deserializes them into the frontend's own models, so a field
//! watchman drops, renames, retypes or makes nullable fails here before either
//! app ships. It also checks that every route operator forwards exists, with
//! the security operator expects.

// The frontend's models, compiled for the host so the server's tests can use
// them; the frontend itself only builds for wasm32.
#[allow(dead_code)]
#[path = "../frontend/models.rs"]
mod frontend_models;

use frontend_models::{
    CertificateExpiry, FiringAlert, HostStatus, LiveCheckStatus, NixosGeneration, PrometheusTarget,
    SloCheckStatus, TaskStatus,
};
use serde::de::DeserializeOwned;
use serde_json::{Map, Value, json};

const OPENAPI: &str = include_str!("../../../watchman/openapi.json");

/// Every route operator forwards to watchman, whether it needs a token, and
/// how the frontend reads its response (`None` if the frontend doesn't).
fn forwarded() -> Vec<(&'static str, bool, Option<Check>)> {
    vec![
        (
            "/api/public/live-status",
            false,
            Some(check::<Vec<LiveCheckStatus>>),
        ),
        (
            "/api/public/slo-status",
            false,
            Some(check::<Vec<SloCheckStatus>>),
        ),
        ("/api/hosts", true, Some(check::<Vec<HostStatus>>)),
        ("/api/up", true, Some(check::<Vec<PrometheusTarget>>)),
        ("/api/alerts", true, Some(check::<Vec<FiringAlert>>)),
        (
            "/api/certificates",
            true,
            Some(check::<Vec<CertificateExpiry>>),
        ),
        ("/api/tasks", true, Some(check::<Vec<TaskStatus>>)),
        (
            "/api/generations",
            true,
            Some(check::<Vec<NixosGeneration>>),
        ),
        ("/api/whoami", true, None),
    ]
}

type Check = fn(&Value) -> Result<(), String>;

fn check<T: DeserializeOwned>(sample: &Value) -> Result<(), String> {
    serde_json::from_value::<T>(sample.clone())
        .map(|_| ())
        .map_err(|error| error.to_string())
}

/// How a sample fills in fields that may be `null`.
#[derive(Clone, Copy)]
enum Nulls {
    /// Every nullable field is `null`: what watchman sends with no data.
    Null,
    /// Every nullable field has a value.
    Present,
}

struct Spec {
    doc: Value,
}

impl Spec {
    fn load() -> Self {
        Self {
            doc: serde_json::from_str(OPENAPI).expect("apps/watchman/openapi.json is valid JSON"),
        }
    }

    fn operation(&self, path: &str) -> Option<&Value> {
        self.doc
            .pointer(&format!("/paths/{}/get", path.replace('/', "~1")))
    }

    fn resolve<'a>(&'a self, schema: &'a Value) -> &'a Value {
        match schema.get("$ref").and_then(Value::as_str) {
            Some(reference) => self
                .doc
                .pointer(reference.trim_start_matches('#'))
                .unwrap_or_else(|| panic!("openapi.json: unresolved {reference}")),
            None => schema,
        }
    }

    fn types(schema: &Value) -> Vec<&str> {
        match schema.get("type") {
            Some(Value::String(one)) => vec![one.as_str()],
            Some(Value::Array(many)) => many.iter().filter_map(Value::as_str).collect(),
            _ => vec![],
        }
    }

    /// A sample of `schema`. `variant` picks which enum value to use, so
    /// repeated array items cover every value.
    fn sample(&self, schema: &Value, nulls: Nulls, variant: usize) -> Value {
        let schema = self.resolve(schema);
        let types = Self::types(schema);
        if types.contains(&"null") && matches!(nulls, Nulls::Null) {
            return Value::Null;
        }
        if let Some(values) = schema.get("enum").and_then(Value::as_array) {
            return values[variant % values.len()].clone();
        }
        match types.iter().copied().find(|t| *t != "null") {
            Some("object") | None if schema.get("properties").is_some() => {
                let mut object = Map::new();
                for (name, property) in schema["properties"].as_object().unwrap() {
                    object.insert(name.clone(), self.sample(property, nulls, variant));
                }
                Value::Object(object)
            }
            Some("array") => {
                let items = &schema["items"];
                let count = self.enum_width(items).max(1);
                Value::Array((0..count).map(|i| self.sample(items, nulls, i)).collect())
            }
            Some("string") => json!("x"),
            Some("number") => json!(0.5),
            Some("integer") => json!(1),
            Some("boolean") => json!(true),
            other => panic!("openapi.json: no sample for type {other:?} in {schema}"),
        }
    }

    /// The most enum values any field of `schema` has, so an array of that
    /// many items exercises them all.
    fn enum_width(&self, schema: &Value) -> usize {
        let schema = self.resolve(schema);
        let own = schema
            .get("enum")
            .and_then(Value::as_array)
            .map_or(0, Vec::len);
        let fields = schema
            .get("properties")
            .and_then(Value::as_object)
            .map_or(0, |properties| {
                properties
                    .values()
                    .map(|property| self.enum_width(property))
                    .max()
                    .unwrap_or(0)
            });
        own.max(fields)
    }
}

#[test]
fn every_forwarded_route_is_in_the_contract_with_the_expected_security() {
    let spec = Spec::load();
    for (path, needs_token, _) in forwarded() {
        let operation = spec
            .operation(path)
            .unwrap_or_else(|| panic!("watchman's openapi.json has no GET {path}"));
        let secured = operation
            .get("security")
            .and_then(Value::as_array)
            .is_some_and(|requirements| !requirements.is_empty());
        assert_eq!(secured, needs_token, "{path}: token requirement differs");
    }
}

#[test]
fn the_frontend_can_read_every_response_watchman_may_send() {
    let spec = Spec::load();
    let mut failures = Vec::new();
    for (path, _, check) in forwarded() {
        let Some(check) = check else { continue };
        let schema = spec
            .operation(path)
            .and_then(|op| op.pointer("/responses/200/content/application~1json/schema"))
            .unwrap_or_else(|| panic!("{path}: no 200 application/json schema"));
        for (nulls, label) in [(Nulls::Present, "with values"), (Nulls::Null, "with nulls")] {
            let sample = spec.sample(schema, nulls, 0);
            if let Err(error) = check(&sample) {
                failures.push(format!("{path} ({label}): {error}"));
            }
        }
    }
    assert!(
        failures.is_empty(),
        "operator's frontend models can't read what watchman's contract allows:\n  {}",
        failures.join("\n  ")
    );
}

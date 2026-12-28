use gloo_net::http::Request;

use crate::frontend::components::summary_panel::{SummaryPanelData, SummaryPanelItem};
use crate::frontend::models::TaskStatus;

pub fn task_summary_panel(tasks: &[TaskStatus]) -> SummaryPanelData {
    let late_count = tasks.iter().filter(|task| task_is_late(task)).count();
    let unknown_count = tasks.iter().filter(|task| task.age_ratio.is_none()).count();
    let ok_count = tasks.len() - late_count - unknown_count;

    let mut items = Vec::new();

    if late_count > 0 {
        items.push(SummaryPanelItem {
            label: "Scheduled tasks late",
            count: late_count,
            pill_class: "status-pill down",
        });
    }

    if ok_count > 0 {
        items.push(SummaryPanelItem {
            label: "Scheduled tasks ok",
            count: ok_count,
            pill_class: "status-pill up",
        });
    }

    if unknown_count > 0 {
        items.push(SummaryPanelItem {
            label: "Scheduled tasks unknown",
            count: unknown_count,
            pill_class: "status-pill unknown",
        });
    }

    SummaryPanelData {
        title: "Scheduled Tasks",
        empty_message: "No task data found.",
        items,
    }
}

pub async fn fetch_tasks() -> Vec<TaskStatus> {
    let mut tasks = match Request::get("/api/tasks").send().await {
        Ok(response) => response.json::<Vec<TaskStatus>>().await.unwrap_or_default(),
        Err(_) => Vec::new(),
    };

    tasks.sort_by(|a, b| {
        a.instance
            .cmp(&b.instance)
            .then_with(|| a.name.cmp(&b.name))
    });

    tasks
}

/// Late once it's 5% past its allowed age. A task with no last-success time
/// isn't counted as late: its state is unknown.
pub fn task_is_late(task: &TaskStatus) -> bool {
    task.age_ratio.is_some_and(|ratio| ratio >= 1.05)
}

/// The task's pill: Late, Ok, or Unknown when it has no last-success time.
pub fn task_pill(task: &TaskStatus) -> (&'static str, &'static str) {
    match task.age_ratio {
        None => ("status-pill unknown", "Unknown"),
        Some(_) if task_is_late(task) => ("status-pill down", "Late"),
        Some(_) => ("status-pill up", "Ok"),
    }
}

pub fn task_status_lines(tasks: &[TaskStatus]) -> Vec<String> {
    let late_count = tasks.iter().filter(|task| task_is_late(task)).count();

    if late_count == 0 {
        Vec::new()
    } else {
        vec![format!("{late_count} scheduled tasks are late.")]
    }
}

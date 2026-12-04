// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

use std::{fs, path::PathBuf};

use nova_vm::{
    ecmascript::{
        AgentOptions, DefaultHostHooks, GcAgent, String, parse_script, script_evaluation,
    },
    engine::Bindable,
};

fn run_test_source(file_name: &str) {
    let d: PathBuf = [env!("CARGO_MANIFEST_DIR"), "tests", "sources", file_name]
        .iter()
        .collect();
    let contents = fs::read_to_string(d.clone()).expect("Should have been able to read the file");

    let mut agent = GcAgent::new(AgentOptions::default(), &DefaultHostHooks);
    let realm = agent.create_default_realm();
    agent.run_in_realm(&realm, |agent, mut gc| {
        let realm = agent.current_realm(gc.nogc());
        let source_text = String::from_string(agent, contents, gc.nogc());
        let script = parse_script(agent, source_text, realm, false, None, gc.nogc()).unwrap();
        if let Err(err) = script_evaluation(agent, script.unbind(), gc.reborrow()) {
            panic!(
                "Test '{}' failed: {:?}",
                d.display(),
                err.unbind().to_string(agent, gc).to_string_lossy(agent)
            )
        }
    });
}

#[test]
fn regexp_flags() {
    run_test_source("regExpFlags.test.js");
}

#[test]
fn string_slice_surrogates() {
    run_test_source("stringSliceSurrogates.test.js");
}

#[test]
fn string_concat_surrogates() {
    run_test_source("stringConcatSurrogates.test.js");
}

#[test]
fn regexp_non_ascii_positions() {
    run_test_source("regExpNonAsciiPositions.test.js");
}

#[test]
fn regexp_captures() {
    run_test_source("regExpCaptures.test.js");
}

#[test]
fn string_search_positions() {
    run_test_source("stringSearchPositions.test.js");
}

#[test]
fn string_replace_string_pattern() {
    run_test_source("stringReplaceStringPattern.test.js");
}

#[test]
fn regexp_named_groups() {
    run_test_source("regExpNamedGroups.test.js");
}

#[test]
fn regexp_multiline_dot_all() {
    run_test_source("regExpMultilineDotAll.test.js");
}

#[test]
fn regexp_ascii_classes() {
    run_test_source("regExpAsciiClasses.test.js");
}

#[test]
fn regexp_to_string() {
    run_test_source("regExpToString.test.js");
}

#[test]
fn regexp_compile() {
    run_test_source("regExpCompile.test.js");
}

#[test]
fn regexp_last_index_receiver() {
    run_test_source("regExpLastIndexReceiver.test.js");
}

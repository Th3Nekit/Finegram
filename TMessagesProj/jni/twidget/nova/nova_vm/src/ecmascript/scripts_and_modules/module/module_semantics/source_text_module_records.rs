// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

//! ### [16.2.1.7 Source Text Module Records](https://tc39.es/ecma262/#sec-source-text-module-records)

use std::{
    marker::PhantomData,
    ops::{Deref, DerefMut},
};

use crate::hashing::AHashSet;
use oxc_ast::ast;
use oxc_diagnostics::OxcDiagnostic;
use oxc_ecmascript::BoundNames;
use oxc_semantic::{AstNodes, Scoping};

use crate::{
    ecmascript::{
        AbstractModule, AbstractModuleMethods, AbstractModuleRecord, AbstractModuleSlots, Agent,
        AsyncEvaluationOrder, AwaitReactionRecord, BUILTIN_STRING_MEMORY, CompileFunctionBodyData,
        Contains, ContainsSymbol, CyclicModuleMethods, CyclicModuleRecord,
        CyclicModuleRecordStatus, CyclicModuleSlots, ECMAScriptCodeEvaluationState, ExceptionType,
        ExecutionContext, FunctionAstRef, FunctionTemplate, GraphLoadingStateRecord, HostDefined,
        JsError, JsResult, LexicallyScopedDeclaration, LexicallyScopedDeclarations, Module,
        ModuleEnvironment, ModuleRequest, ModuleRequestRecord, OrdinaryObject, ParseResult,
        Promise, PromiseCapability, PromiseReactionHandler, PropertyKey, Realm, ResolveSetEntry,
        ResolvedBinding, ScriptOrModule, SourceCode, SourceCodeType, String, Value,
        VarScopedDeclaration, VarScopedDeclarations, create_import_binding,
        create_indirect_import_binding, get_imported_module, get_module_namespace,
        initialize_import_binding, inner_module_evaluation, inner_module_linking,
        inner_module_loading, inner_promise_then,
        instantiate_ordinary_function_object_from_template, new_module_environment,
    },
    engine::{
        Bindable, Executable, ExecutionResult, GcScope, GcToken, HeapRootData, NoGcScope, Scopable,
        Scoped, Vm,
    },
    heap::{CompactionLists, CreateHeapData, Heap, HeapIndexHandle, HeapMarkAndSweep, WorkQueues},
    ndt,
};

#[derive(Debug, Bindable)]
/// ### [16.2.1.7 Source Text Module Records](https://tc39.es/ecma262/#sec-source-text-module-records)
pub(crate) struct SourceTextModuleRecord<'a> {
    abstract_fields: AbstractModuleRecord<'a>,
    cyclic_fields: CyclicModuleRecord<'a>,
    /// ### \[\[ECMAScriptCode]]
    ///
    /// The module body compiled when it was parsed; taken when it is
    /// evaluated.
    executable: Option<Executable<'a>>,
    /// What InitializeEnvironment needs from the module body.
    declarations: ModuleDeclarations,
    /// Compiled bytecode of \[\[ECMAScriptCode]], placed here for resuming
    /// async module evaluation after an await.
    compiled_bytecode: Option<Executable<'a>>,
    /// ### \[\[Context]]
    ///
    /// an ECMAScript code execution context or empty
    ///
    /// The execution context associated with this module. It is empty until
    /// the module's environment has been initialized.
    context: (),
    /// ### \[\[ImportMeta]]
    ///
    /// An object exposed through the import.meta meta property. It is empty
    /// until it is accessed by ECMAScript code.
    import_meta: Option<OrdinaryObject<'a>>,
    /// ### \[\[ImportEntries]]
    ///
    /// A List of ImportEntry records derived from the code of this module.
    import_entries: Box<[ImportEntryRecord<'static>]>,
    /// ### \[\[LocalExportEntries]]
    ///
    /// A List of ExportEntry records derived from the code of this module that
    /// correspond to declarations that occur within the module.
    local_export_entries: Box<[LocalExportEntryRecord<'static>]>,
    /// ### \[\[IndirectExportEntries]]
    ///
    /// A List of ExportEntry records derived from the code of this module that
    /// correspond to reexported imports that occur within the module or
    /// exports from export * as namespace declarations.
    indirect_export_entries: Box<[IndirectExportEntryRecord<'static>]>,
    /// ### \[\[StarExportEntries]]
    ///
    /// A List of ExportEntry records derived from the code of this module that
    /// correspond to export * declarations that occur within the module, not
    /// including export * as namespace declarations.
    ///
    /// > NOTE: These are references to \[\[RequestedModules]] list.
    star_export_entries: Box<[ModuleRequest<'static>]>,

    /// Source text of the script
    ///
    /// The source text is kept in the heap strings vector, through the
    /// SourceCode struct.
    pub(crate) source_code: SourceCode<'a>,
}

/// ### [16.2.1.7 Source Text Module Records](https://tc39.es/ecma262/#sec-source-text-module-records)
///
/// A _Source Text Module Record_ is used to represent information about a
/// module that was defined from ECMAScript source text that was parsed using
/// the goal symbol _Module_. They are also colloquially known as "ECMAScript
/// modules" and are the recommended way of executing JavaScript code in the
/// Nova JavaScript engine.
///
/// To create a [`SourceTextModule`], parse a source text using the
/// [`parse_module`] function. To run the module, use the [`Agent::run_module`]
/// function.
///
/// [`SourceTextModule`]: SourceTextModule
/// [`parse_module`]: parse_module
/// [`Agent::run_module`]: crate::ecmascript::Agent::run_module
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Bindable)]
#[repr(transparent)]
pub struct SourceTextModule<'a>(u32, PhantomData<&'a GcToken>);

impl core::fmt::Debug for SourceTextModule<'_> {
    fn fmt(&self, f: &mut core::fmt::Formatter<'_>) -> core::fmt::Result {
        write!(f, "SourceTextModuleRecord {{ index: {}, ... }}", self.0)
    }
}

impl<'m> SourceTextModule<'m> {
    fn get<'a>(
        self,
        agent: &'a impl AsRef<SourceTextModuleHeap>,
    ) -> &'a SourceTextModuleRecord<'m> {
        &agent.as_ref()[self.0 as usize]
    }

    fn get_mut(
        self,
        agent: &mut impl AsMut<SourceTextModuleHeap>,
    ) -> &mut SourceTextModuleRecord<'static> {
        &mut agent.as_mut()[self.0 as usize]
    }

    pub(crate) fn get_index(self) -> usize {
        self.0 as usize
    }

    /// ### \[\[CycleRoot]]
    pub(super) fn get_cycle_root(self, agent: &Agent) -> Option<SourceTextModule<'m>> {
        self.get(agent).cyclic_fields.get_cycle_root()
    }

    /// ### \[\[CycleRoot]]
    pub(super) fn set_cycle_root(self, agent: &mut Agent, module: SourceTextModule<'m>) {
        self.get_mut(agent).cyclic_fields.set_cycle_root(module)
    }

    /// Get a loaded module by module request reference.
    pub(super) fn get_loaded_module(
        self,
        agent: &Agent,
        request: ModuleRequest<'m>,
    ) -> Option<AbstractModule<'m>> {
        self.get(agent)
            .cyclic_fields
            .get_loaded_module(agent, request)
    }

    /// Insert a loaded module into the module's requested modules.
    pub(super) fn insert_loaded_module(
        self,
        agent: &mut Agent,
        request: ModuleRequest,
        module: AbstractModule,
    ) {
        let requests = &agent.heap.module_request_records;
        let source_text_module_records = &mut agent.heap.source_text_module_records;
        self.get_mut(source_text_module_records)
            .cyclic_fields
            .insert_loaded_module(requests, request.unbind(), module.unbind())
    }

    /// Get the requested modules as a slice.
    ///
    /// ## Correctness
    ///
    /// The `self` SourceTextModule must be valid (not use-after-free) when
    /// this call is performed: a use-after-free `self` leads to a panic or the
    /// conceptually wrong module's requests.
    pub(super) fn get_requested_modules<'a>(self, agent: &'a Agent) -> &'a [ModuleRequest<'m>] {
        self.get(agent).cyclic_fields.get_requested_modules()
    }

    /// The request at `index` in \[\[RequestedModules]], looked up anew so
    /// that the Agent may change between two calls.
    pub(super) fn get_requested_module(
        self,
        agent: &Agent,
        index: usize,
    ) -> Option<ModuleRequest<'m>> {
        self.get_requested_modules(agent).get(index).copied()
    }

    /// Take the module body compiled when the module was parsed.
    fn take_ecmascript_code(self, agent: &mut Agent) -> Executable<'m> {
        self.get_mut(agent)
            .executable
            .take()
            .expect("a module is evaluated once")
    }

    pub(crate) fn get_executable(self, agent: &Agent) -> Executable<'m> {
        self.get(agent).compiled_bytecode.unwrap()
    }

    fn set_executable(self, agent: &mut Agent, executable: Executable<'m>) {
        assert!(
            self.get_mut(agent)
                .compiled_bytecode
                .replace(executable.unbind())
                .is_none()
        );
    }

    /// ### \[\[ImportMeta]]
    pub(crate) fn get_import_meta(self, agent: &Agent) -> Option<OrdinaryObject<'m>> {
        self.get(agent).import_meta
    }

    /// Set \[\[ImportMeta]]
    ///
    /// ## Panics
    ///
    /// Panics if \[\[ImportMeta]] is already set.
    pub(crate) fn set_import_meta(self, agent: &mut Agent, object: OrdinaryObject<'m>) {
        assert!(
            self.get_mut(agent)
                .import_meta
                .replace(object.unbind())
                .is_none()
        );
    }

    /// ### \[\[ImportEntries]]
    fn import_entries<'a>(self, agent: &'a Agent) -> &'a [ImportEntryRecord<'m>] {
        &self.get(agent).import_entries
    }

    /// ### \[\[LocalExportEntries]]
    fn local_export_entries(
        self,
        agent: &impl AsRef<SourceTextModuleHeap>,
    ) -> &[LocalExportEntryRecord<'m>] {
        &self.get(agent).local_export_entries
    }

    /// ### \[\[IndirectExportEntries]]
    fn indirect_export_entries<'a>(
        self,
        agent: &'a impl AsRef<SourceTextModuleHeap>,
    ) -> &'a [IndirectExportEntryRecord<'m>] {
        &self.get(agent).indirect_export_entries
    }

    /// ### \[\[StarExportEntries]]
    fn star_export_entries<'a>(
        self,
        agent: &'a impl AsRef<SourceTextModuleHeap>,
    ) -> &'a [ModuleRequest<'m>] {
        &self.unbind().get(agent).star_export_entries
    }

    /// ### \[\[EvaluationError]]
    pub(super) fn evaluation_error<'gc>(
        self,
        agent: &Agent,
        gc: NoGcScope<'gc, '_>,
    ) -> JsResult<'gc, ()> {
        self.get(agent).cyclic_fields.evaluation_error(gc)
    }

    /// Set \[\[EvaluationError]] to error and \[\[Status]] to evaluated.
    pub(super) fn set_evaluation_error(self, agent: &mut Agent, error: JsError) {
        self.get_mut(agent)
            .cyclic_fields
            .set_evaluation_error(error)
    }

    /// Get a reference to the module's source code storage.
    fn source_code(self, agent: &Agent) -> SourceCode<'m> {
        self.get(agent).source_code
    }

    /// ### \[\[DFSAncestorIndex]]
    pub(super) fn dfs_ancestor_index(self, agent: &Agent) -> u32 {
        self.get(agent).cyclic_fields.dfs_ancestor_index()
    }

    /// Set \[\[DFSAncestorIndex]] to value if it is larger than previous.
    pub(super) fn set_dfs_ancestor_index(self, agent: &mut Agent, value: u32) {
        self.get_mut(agent)
            .cyclic_fields
            .set_dfs_ancestor_index(value);
    }

    /// ### \[\[DFSIndex]]
    pub(super) fn dfs_index(self, agent: &Agent) -> u32 {
        self.get(agent).cyclic_fields.dfs_index()
    }

    /// Set \[\[DFSIndex]] and \[\[DFSAncestorIndex]] to index.
    pub(super) fn set_dfs_index(self, agent: &mut Agent, index: u32) {
        self.get_mut(agent).cyclic_fields.set_dfs_index(index);
    }

    /// Set module.\[\[Status]] to unlinked.
    pub(super) fn set_unlinked(self, agent: &mut Agent) {
        self.get_mut(agent).cyclic_fields.set_unlinked()
    }

    /// Set module.\[\[Status]] to linking.
    pub(super) fn set_linking(self, agent: &mut Agent) {
        self.get_mut(agent).cyclic_fields.set_linking()
    }

    /// Set module.\[\[Status]] to linked.
    pub(super) fn set_linked(self, agent: &mut Agent) {
        self.get_mut(agent).cyclic_fields.set_linked()
    }

    /// Set module.\[\[Status]] to evaluating.
    pub(super) fn set_evaluating(self, agent: &mut Agent) {
        self.get_mut(agent).cyclic_fields.set_evaluating()
    }

    /// Set module.\[\[Status]] to evaluating-async.
    pub(super) fn set_evaluating_async(self, agent: &mut Agent) {
        self.get_mut(agent).cyclic_fields.set_evaluating_async()
    }

    /// Set module.\[\[Status]] to evaluated.
    pub(super) fn set_evaluated(self, agent: &mut Agent) {
        self.get_mut(agent).cyclic_fields.set_evaluated()
    }
}

impl<'a> From<Scoped<'a, SourceTextModule<'static>>> for Scoped<'a, AbstractModule<'static>> {
    fn from(value: Scoped<'a, SourceTextModule<'static>>) -> Self {
        Scoped::from_root_repr(value.into_root_repr())
    }
}

/// # [ImportEntry Record Fields](https://tc39.es/ecma262/#table-importentry-record-fields)
#[derive(Debug, Clone, Copy, Bindable)]
struct ImportEntryRecord<'a> {
    /// ### \[\[ModuleRequest]]
    ///
    /// ModuleRequest Record representing the ModuleSpecifier and import
    /// attributes of the ImportDeclaration.
    module_request: ModuleRequest<'a>,
    /// ### \[\[ImportName]]
    ///
    /// The name under which the desired binding is exported by the module
    /// identified by \[\[ModuleRequest]]. The value namespace-object indicates
    /// that the import request is for the target module's namespace object.
    ///
    /// Note: If the \[\[ImportName]] is NAMESPACE-OBJECT, then the value is
    /// None.
    import_name: Option<String<'a>>,
    /// ### \[\[LocalName]]
    ///
    /// The name that is used to locally access the imported value from within
    /// the importing module.
    local_name: String<'a>,
}

/// # [ExportEntry Record Fields](https://tc39.es/ecma262/#table-exportentry-records)
///
/// This struct is used for local export declarations.
///
/// ### Examples
///
/// ```javascript
/// export x;
/// export var x;
/// export let x;
/// export const x;
/// export function x() {}
/// export class X {}
/// ```
#[derive(Debug, Clone, Copy, Bindable)]
struct LocalExportEntryRecord<'a> {
    /// ### \[\[ExportName]]
    ///
    /// The name used to export this binding by this module.
    export_name: String<'a>,
    /// ### \[\[LocalName]]
    ///
    /// The name that is used to locally access the exported value from within
    /// the importing module.
    local_name: String<'a>,
}

/// # [ExportEntry Record Fields](https://tc39.es/ecma262/#table-exportentry-records)
///
/// This struct is used for re-export declarations.
///
/// ### Examples
///
/// ```javascript
/// export * as ns from "mod";
/// export { x } from "mod";
/// export { v as x } from "mod";
/// ```
#[derive(Debug, Clone, Copy, Bindable)]
struct IndirectExportEntryRecord<'a> {
    /// ### \[\[ExportName]]
    ///
    /// The name used to export this binding by this module.
    export_name: String<'a>,
    /// ### \[\[ModuleRequest]]
    ///
    /// The ModuleRequest Record representing the ModuleSpecifier and import
    /// attributes of the ExportDeclaration.
    module_request: ModuleRequest<'a>,
    /// ### \[\[ImportName]]
    ///
    /// The name under which the desired binding is exported by the module
    /// identified by \[\[ModuleRequest]]. None is used for
    /// `export * as ns from "mod"` declarations.
    import_name: Option<String<'a>>,
}

impl<'a> From<SourceTextModule<'a>> for ScriptOrModule<'a> {
    fn from(value: SourceTextModule<'a>) -> Self {
        ScriptOrModule::SourceTextModule(value)
    }
}

impl AbstractModuleSlots for SourceTextModule<'_> {
    fn environment<'a>(
        self,
        agent: &Agent,
        gc: NoGcScope<'a, '_>,
    ) -> Option<ModuleEnvironment<'a>> {
        self.get(agent).abstract_fields.environment().bind(gc)
    }

    fn set_environment(self, agent: &mut Agent, env: ModuleEnvironment) {
        self.get_mut(agent).abstract_fields.set_environment(env);
    }

    fn namespace<'a>(self, agent: &Agent, gc: NoGcScope<'a, '_>) -> Option<Module<'a>> {
        self.get(agent).abstract_fields.namespace().bind(gc)
    }

    fn set_namespace(self, agent: &mut Agent, namespace: Module) {
        self.get_mut(agent).abstract_fields.set_namespace(namespace);
    }

    fn realm<'a>(self, agent: &Agent, gc: NoGcScope<'a, '_>) -> Realm<'a> {
        self.get(agent).abstract_fields.realm().bind(gc)
    }

    fn host_defined(self, agent: &Agent) -> Option<HostDefined> {
        self.get(agent).abstract_fields.host_defined()
    }
}

impl AbstractModuleMethods for SourceTextModule<'_> {
    /// ### [16.2.1.6.1.1 LoadRequestedModules ( \[ hostDefined \] )](https://tc39.es/ecma262/#sec-LoadRequestedModules)
    ///
    /// The LoadRequestedModules concrete method of a Cyclic Module Record
    /// module takes optional argument hostDefined (anything) and returns a
    /// Promise. It populates the \[\[LoadedModules]] of all the Module Records
    /// in the dependency graph of module (most of the work is done by the
    /// auxiliary function InnerModuleLoading). It takes an optional
    /// hostDefined parameter that is passed to the HostLoadImportedModule
    /// hook.
    ///
    /// > NOTE: The hostDefined parameter can be used to pass additional
    /// > information necessary to fetch the imported modules. It is used, for
    /// > example, by HTML to set the correct fetch destination for
    /// > `<link rel="preload" as="...">` tags. import() expressions never set
    /// > the hostDefined parameter.
    fn load_requested_modules<'a>(
        self,
        agent: &mut Agent,
        host_defined: Option<HostDefined>,
        gc: NoGcScope<'a, '_>,
    ) -> Promise<'a> {
        let module = self.bind(gc);
        // 1. If hostDefined is not present, let hostDefined be empty.
        // 2. Let pc be ! NewPromiseCapability(%Promise%).
        // 3. Let state be the GraphLoadingState Record {
        let mut state = GraphLoadingStateRecord {
            // [[PromiseCapability]]: pc,
            promise_capability: PromiseCapability::new(agent, gc),
            // [[IsLoading]]: true,
            is_loading: true,
            // [[PendingModulesCount]]: 1,
            pending_modules_count: 1,
            // [[Visited]]: « »,
            visited: vec![],
            // [[HostDefined]]: hostDefined
            host_defined,
        };
        // }.
        // 4. Perform InnerModuleLoading(state, module).
        inner_module_loading(agent, &mut state, module.into(), gc);
        // 5. Return pc.[[Promise]].
        state.promise_capability.promise()
    }

    /// ### [16.2.1.7.2.1 GetExportedNames ( \[ exportStarSet \] )](https://tc39.es/ecma262/#sec-getexportednames)
    ///
    /// The GetExportedNames concrete method of a Source Text Module Record
    /// module takes optional argument exportStarSet (a List of Source Text
    /// Module Records) and returns a List of Strings.
    ///
    /// > NOTE: GetExportedNames does not filter out or throw an exception for
    /// > names that have ambiguous star export bindings.
    fn get_exported_names<'a>(
        self,
        agent: &Agent,
        export_start_set: &mut Vec<SourceTextModule<'a>>,
        gc: NoGcScope<'a, '_>,
    ) -> Vec<String<'a>> {
        let module = self.bind(gc);
        // 1. Assert: module.[[Status]] is not new.
        debug_assert!(!matches!(
            module.status(agent),
            CyclicModuleRecordStatus::New
        ));
        // 2. If exportStarSet is not present, set exportStarSet to a new empty
        //    List.
        // 3. If exportStarSet contains module, then
        if export_start_set.contains(&module) {
            // a. Assert: We've reached the starting point of an export * circularity.
            // b. Return a new empty List.
            return vec![];
        }
        // 4. Append module to exportStarSet.
        export_start_set.push(module);
        // 5. Let exportedNames be a new empty List.
        let mut exported_names = vec![];
        // 6. For each ExportEntry Record e of module.[[LocalExportEntries]], do
        for e in module.local_export_entries(agent) {
            // a. Assert: module provides the direct binding for this export.
            // b. Assert: e.[[ExportName]] is not null.
            // c. Append e.[[ExportName]] to exportedNames.
            exported_names.push(e.export_name);
        }
        // 7. For each ExportEntry Record e of module.[[IndirectExportEntries]], do
        for e in module.indirect_export_entries(agent) {
            // a. Assert: module imports a specific binding for this export.
            // b. Assert: e.[[ExportName]] is not null.
            // c. Append e.[[ExportName]] to exportedNames.
            exported_names.push(e.export_name);
        }
        // 8. For each ExportEntry Record e of module.[[StarExportEntries]], do
        for e in module.star_export_entries(agent) {
            // a. Assert: e.[[ModuleRequest]] is not null.
            // b. Let requestedModule be GetImportedModule(module, e.[[ModuleRequest]]).
            let requested_module = get_imported_module(agent, module, *e, gc);
            // c. Let starNames be requestedModule.GetExportedNames(exportStarSet).
            let star_names = requested_module.get_exported_names(agent, export_start_set, gc);
            // d. For each element n of starNames, do
            for n in star_names {
                // i. If n is not "default", then
                if n != BUILTIN_STRING_MEMORY.default {
                    // 1. If exportedNames does not contain n, then
                    if !exported_names.contains(&n) {
                        // a. Append n to exportedNames.
                        exported_names.push(n);
                    }
                }
            }
        }
        // 9. Return exportedNames.
        exported_names
    }

    /// ### [16.2.1.7.2.2 ResolveExport ( exportName \[ , resolveSet \] )](https://tc39.es/ecma262/#sec-resolveexport)
    ///
    /// The ResolveExport concrete method of a Source Text Module Record module
    /// takes argument exportName (a String) and optional argument resolveSet
    /// (a List of Records with fields \[\[Module]] (a Module Record) and
    /// \[\[ExportName]] (a String)) and returns a ResolvedBinding Record,
    /// null, or ambiguous.
    ///
    /// ResolveExport attempts to resolve an imported binding to the actual
    /// defining module and local binding name. The defining module may be the
    /// module represented by the Module Record this method was invoked on or
    /// some other module that is imported by that module. The parameter
    /// resolveSet is used to detect unresolved circular import/export paths.
    /// If a pair consisting of specific Module Record and exportName is
    /// reached that is already in resolveSet, an import circularity has been
    /// encountered. Before recursively calling ResolveExport, a pair
    /// consisting of module and exportName is added to resolveSet.
    ///
    /// If a defining module is found, a ResolvedBinding Record { \[\[Module]],
    /// \[\[BindingName]] } is returned. This record identifies the resolved
    /// binding of the originally requested export, unless this is the export
    /// of a namespace with no local binding. In this case, \[\[BindingName]]
    /// will be set to namespace. If no definition was found or the request is
    /// found to be circular, null is returned. If the request is found to be
    /// ambiguous, ambiguous is returned.
    fn resolve_export<'a>(
        self,
        agent: &Agent,
        export_name: String,
        resolve_set: &mut Vec<ResolveSetEntry<'a>>,
        gc: NoGcScope<'a, '_>,
    ) -> Option<ResolvedBinding<'a>> {
        let module = self.bind(gc);
        let export_name = export_name.bind(gc);
        // 1. Assert: module.[[Status]] is not new.
        debug_assert!(!matches!(
            module.status(agent),
            CyclicModuleRecordStatus::New
        ));
        // 2. If resolveSet is not present, set resolveSet to a new empty List.
        // 3. For each Record { [[Module]], [[ExportName]] } r of resolveSet, do
        // a. If module and r.[[Module]] are the same Module Record and exportName is r.[[ExportName]], then
        if resolve_set
            .iter()
            .any(|r| module == r.module && export_name == r.export_name)
        {
            // i. Assert: This is a circular import request.
            // ii. Return null.
            return None;
        }

        // 4. Append the Record { [[Module]]: module, [[ExportName]]: exportName } to resolveSet.
        resolve_set.push(ResolveSetEntry {
            module,
            export_name,
        });
        // 5. For each ExportEntry Record e of module.[[LocalExportEntries]], do
        for e in module.local_export_entries(agent) {
            // a. If e.[[ExportName]] is exportName, then
            if e.export_name == export_name {
                // i. Assert: module provides the direct binding for this export.
                // ii. Return ResolvedBinding Record {
                return Some(ResolvedBinding::Resolved {
                    // [[Module]]: module,
                    module: module.into(),
                    // [[BindingName]]: e.[[LocalName]]
                    binding_name: Some(e.local_name),
                });
                // }.
            }
        }

        // 6. For each ExportEntry Record e of module.[[IndirectExportEntries]], do
        for e in module.indirect_export_entries(agent) {
            // a. If e.[[ExportName]] is exportName, then
            if e.export_name == export_name {
                // i. Assert: e.[[ModuleRequest]] is not null.
                // ii. Let importedModule be GetImportedModule(module, e.[[ModuleRequest]]).
                let imported_module = get_imported_module(agent, module, e.module_request, gc);
                // iii. If e.[[ImportName]] is all, then
                if let Some(import_name) = e.import_name {
                    // iv. Else,
                    // 1. Assert: module imports a specific binding for this export.
                    // 2. Assert: e.[[ImportName]] is a String.
                    // 3. Return importedModule.ResolveExport(e.[[ImportName]], resolveSet).
                    return imported_module.resolve_export(agent, import_name, resolve_set, gc);
                } else {
                    // 1. Assert: module does not provide the direct binding for this export.
                    // 2. Return ResolvedBinding Record { [[Module]]: importedModule, [[BindingName]]: namespace }.
                    return Some(ResolvedBinding::Resolved {
                        module: imported_module,
                        binding_name: None,
                    });
                }
            }
        }

        // 7. If exportName is "default", then
        if export_name == BUILTIN_STRING_MEMORY.default {
            // a. Assert: A default export was not explicitly defined by this
            //    module.
            // b. Return null.
            // c. NOTE: A default export cannot be provided by an export * from
            //    "mod" declaration.
            return None;
        }

        // 8. Let starResolution be null.
        let mut star_resolution = None;
        // 9. For each ExportEntry Record e of module.[[StarExportEntries]], do
        for e in module.star_export_entries(agent) {
            // a. Assert: e.[[ModuleRequest]] is not null.
            // b. Let importedModule be GetImportedModule(module, e.[[ModuleRequest]]).
            let imported_module = get_imported_module(agent, module, *e, gc);
            // c. Let resolution be importedModule.ResolveExport(exportName, resolveSet).
            let resolution = imported_module.resolve_export(agent, export_name, resolve_set, gc);
            // d. If resolution is ambiguous, return ambiguous.
            if matches!(resolution, Some(ResolvedBinding::Ambiguous)) {
                return resolution;
            }
            // e. If resolution is not null, then
            if let Some(resolution) = resolution {
                // i. Assert: resolution is a ResolvedBinding Record.
                let ResolvedBinding::Resolved {
                    module: resolution_module,
                    binding_name: resolution_binding_name,
                } = resolution
                else {
                    unreachable!()
                };
                // ii. If starResolution is null, then
                if star_resolution.is_none() {
                    // 1. Set starResolution to resolution.
                    star_resolution = Some(resolution);
                } else {
                    let Some(ResolvedBinding::Resolved {
                        module: star_resolution_module,
                        binding_name: star_resolution_binding_name,
                    }) = star_resolution
                    else {
                        unreachable!()
                    };
                    // iii. Else,
                    // 1. Assert: There is more than one * import that includes
                    // the requested name.
                    debug_assert!(module.star_export_entries(agent).len() > 1);
                    // 2. If resolution.[[Module]] and starResolution.[[Module]]
                    //    are not the same Module Record, return ambiguous.
                    if resolution_module != star_resolution_module {
                        return Some(ResolvedBinding::Ambiguous);
                    }
                    // 3. If resolution.[[BindingName]] is not
                    //    starResolution.[[BindingName]] and either
                    //    resolution.[[BindingName]] or
                    //    starResolution.[[BindingName]] is namespace, return
                    //    ambiguous.
                    if resolution_binding_name != star_resolution_binding_name
                        && (resolution_binding_name.is_none()
                            || star_resolution_binding_name.is_none())
                    {
                        return Some(ResolvedBinding::Ambiguous);
                    }
                    // 4. If resolution.[[BindingName]] is a String,
                    //    starResolution.[[BindingName]] is a String, and
                    //    resolution.[[BindingName]] is not
                    //    starResolution.[[BindingName]], return ambiguous.
                    if resolution_binding_name.is_some()
                        && star_resolution_binding_name.is_some()
                        && resolution_binding_name != star_resolution_binding_name
                    {
                        return Some(ResolvedBinding::Ambiguous);
                    }
                }
            }
        }

        // 10. Return starResolution.
        star_resolution
    }

    /// ### [16.2.1.6.1.2 Link ( )](https://tc39.es/ecma262/#sec-moduledeclarationlinking)
    ///
    /// The Link concrete method of a Cyclic Module Record module takes no
    /// arguments and returns either a normal completion containing unused or a
    /// throw completion. On success, Link transitions this module's
    /// \[\[Status]] from unlinked to linked. On failure, an exception is thrown
    /// and this module's \[\[Status]] remains unlinked. (Most of the work is
    /// done by the auxiliary function InnerModuleLinking.)
    fn link<'a>(self, agent: &mut Agent, gc: NoGcScope<'a, '_>) -> JsResult<'a, ()> {
        let module = self.bind(gc);
        // 1. Assert: module.[[Status]] is one of unlinked, linked, evaluating-async, or evaluated.
        debug_assert!(matches!(
            module.status(agent),
            CyclicModuleRecordStatus::Unlinked
                | CyclicModuleRecordStatus::Linked
                | CyclicModuleRecordStatus::EvaluatingAsync
                | CyclicModuleRecordStatus::Evaluated
        ));
        // 2. Let stack be a new empty List.
        let mut stack = Vec::with_capacity(8);
        // 3. Let result be Completion(InnerModuleLinking(module, stack, 0)).
        let result = inner_module_linking(agent, module.into(), &mut stack, 0, gc);
        // 4. If result is an abrupt completion, then
        if let Err(result) = result {
            // a. For each Cyclic Module Record m of stack, do
            //         i. Assert: m.[[Status]] is linking.
            //         ii. Set m.[[Status]] to unlinked.
            module.set_unlinked(agent);
            // b. Assert: module.[[Status]] is unlinked.
            debug_assert!(matches!(
                module.status(agent),
                CyclicModuleRecordStatus::Unlinked
            ));
            // c. Return ? result.
            return Err(result);
        }
        // 5. Assert: module.[[Status]] is one of linked, evaluating-async, or
        //    evaluated.
        debug_assert!(matches!(
            module.status(agent),
            CyclicModuleRecordStatus::Linked
                | CyclicModuleRecordStatus::EvaluatingAsync
                | CyclicModuleRecordStatus::Evaluated
        ));
        // 6. Assert: stack is empty.
        // 7. Return unused.
        Ok(())
    }

    /// ### [16.2.1.6.1.3 Evaluate ( )](https://tc39.es/ecma262/#sec-moduleevaluation)
    ///
    /// The Evaluate concrete method of a Cyclic Module Record module takes no
    /// arguments and returns a Promise. Evaluate transitions this module's
    /// \[\[Status]] from linked to either evaluating-async or evaluated. The
    /// first time it is called on a module in a given strongly connected
    /// component, Evaluate creates and returns a Promise which resolves when
    /// the module has finished evaluating. This Promise is stored in the
    /// \[\[TopLevelCapability]] field of the \[\[CycleRoot]] for the component.
    /// Future invocations of Evaluate on any module in the component return the
    /// same Promise. (Most of the work is done by the auxiliary function
    /// InnerModuleEvaluation.)
    fn evaluate<'gc>(self, agent: &mut Agent, mut gc: GcScope<'gc, '_>) -> Promise<'gc> {
        let mut module = self.bind(gc.nogc());
        // 1. Assert: This call to Evaluate is not happening at the same time
        //    as another call to Evaluate within the surrounding agent.
        // 2. Assert: module.[[Status]] is one of linked, evaluating-async, or
        //    evaluated.
        assert!(matches!(
            module.status(agent),
            CyclicModuleRecordStatus::Linked
                | CyclicModuleRecordStatus::EvaluatingAsync
                | CyclicModuleRecordStatus::Evaluated
        ));
        // 3. If module.[[Status]] is either evaluating-async or evaluated,
        if matches!(
            module.status(agent),
            CyclicModuleRecordStatus::EvaluatingAsync | CyclicModuleRecordStatus::Evaluated
        ) {
            // set module to module.[[CycleRoot]].
            // Note: a module whose evaluation threw has no [[CycleRoot]]; it
            // keeps its own [[TopLevelCapability]] (rejected with the error)
            // or InnerModuleEvaluation returns its [[EvaluationError]].
            if let Some(cycle_root) = module.get_cycle_root(agent) {
                module = cycle_root;
            }
        }
        // 4. If module.[[TopLevelCapability]] is not empty, then
        if let Some(top_level_capability) = module.top_level_capability(agent) {
            // a. Return module.[[TopLevelCapability]].[[Promise]].
            return top_level_capability.promise.unbind().bind(gc.into_nogc());
        }
        // 5. Let stack be a new empty List.
        let mut stack = vec![];
        // 6. Let capability be ! NewPromiseCapability(%Promise%).
        let capability = PromiseCapability::new(agent, gc.nogc());
        // 7. Set module.[[TopLevelCapability]] to capability.
        module.set_top_level_capability(agent, capability);
        // 8. Let result be Completion(InnerModuleEvaluation(module, stack, 0)).
        let scoped_module = module.scope(agent, gc.nogc());
        let result = inner_module_evaluation(
            agent,
            scoped_module.clone().into(),
            &mut stack,
            0,
            gc.reborrow(),
        )
        .unbind()
        .bind(gc.nogc());
        let module = scoped_module.get(agent).bind(gc.nogc());
        // 9. If result is an abrupt completion, then
        if let Err(result) = result {
            // a. For each Cyclic Module Record m of stack, do
            for m in stack {
                let m = m.get(agent).bind(gc.nogc());
                // i. Assert: m.[[Status]] is evaluating.
                debug_assert!(matches!(
                    m.status(agent),
                    CyclicModuleRecordStatus::Evaluating
                ));
                // ii. Assert: m.[[AsyncEvaluationOrder]] is unset.
                // iii. Set m.[[Status]] to evaluated.
                // iv. Set m.[[EvaluationError]] to result.
                m.set_evaluation_error(agent, result);
            }
            // b. Assert: module.[[Status]] is evaluated.
            debug_assert!(matches!(
                module.status(agent),
                CyclicModuleRecordStatus::Evaluated
            ));
            // c. Assert: module.[[EvaluationError]] and result are the same Completion Record.
            debug_assert_eq!(module.evaluation_error(agent, gc.nogc()), Err(result));
            let module = module.unbind();
            let result = result.unbind();
            let gc = gc.into_nogc();
            let module = module.bind(gc);
            let result = result.bind(gc);
            let capability = module.top_level_capability(agent).bind(gc).unwrap();
            // d. Perform ! Call(capability.[[Reject]], undefined, « result.[[Value]] »).
            capability.reject(agent, result.value().unbind(), gc);
            return capability.promise();
        }
        // 10. Else,
        // a. Assert: module.[[Status]] is either evaluating-async or evaluated.
        debug_assert!(matches!(
            module.status(agent),
            CyclicModuleRecordStatus::EvaluatingAsync | CyclicModuleRecordStatus::Evaluated
        ));
        // b. Assert: module.[[EvaluationError]] is empty.
        debug_assert!(module.evaluation_error(agent, gc.nogc()).is_ok());
        // d. Assert: stack is empty.
        debug_assert!(stack.is_empty());
        let module = module.unbind();
        let gc = gc.into_nogc();
        let module = module.bind(gc);
        let capability = module.top_level_capability(agent).bind(gc).unwrap();
        // c. If module.[[Status]] is evaluated, then
        if matches!(module.status(agent), CyclicModuleRecordStatus::Evaluated) {
            // i. NOTE: This implies that evaluation of module completed
            //    synchronously.
            // ii. Assert: module.[[AsyncEvaluationOrder]] is unset.
            // iii. Perform ! Call(capability.[[Resolve]], undefined, « undefined »).
            capability.resolve_or_defer(agent, Value::Undefined, gc);
        }
        // 11. Return capability.[[Promise]].
        capability.promise()
    }
}

impl CyclicModuleSlots for SourceTextModule<'_> {
    fn status(self, agent: &Agent) -> CyclicModuleRecordStatus {
        self.get(agent).cyclic_fields.status()
    }

    fn has_tla(self, agent: &Agent) -> bool {
        self.get(agent).cyclic_fields.has_tla()
    }

    /// ### \[\[AsyncEvaluationOrder]]
    fn async_evaluation_order(self, agent: &Agent) -> Option<AsyncEvaluationOrder> {
        self.get(agent).cyclic_fields.async_evaluation_order()
    }

    /// Set \[\[AsyncEvaluationOrder]]
    fn set_async_evaluation_order(self, agent: &mut Agent, order: u32) {
        self.get_mut(agent)
            .cyclic_fields
            .set_async_evaluation_order(order)
    }

    fn pending_async_dependencies(self, agent: &Agent) -> Option<u32> {
        self.get(agent).cyclic_fields.pending_async_dependencies()
    }

    fn increment_pending_async_dependencies(self, agent: &mut Agent) {
        self.get_mut(agent)
            .cyclic_fields
            .increment_pending_async_dependencies();
    }

    fn decrement_pending_async_dependencies(self, agent: &mut Agent) {
        self.get_mut(agent)
            .cyclic_fields
            .decrement_pending_async_dependencies();
    }

    /// ### \[\[AsyncParentModules]].
    fn get_async_parent_modules<'a>(self, agent: &'a Agent) -> &'a [SourceTextModule<'a>] {
        self.unbind()
            .get(agent)
            .cyclic_fields
            .get_async_parent_modules()
    }

    /// Append a CyclicModule to \[\[AsyncParentModules]].
    fn append_async_parent_module(self, agent: &mut Agent, module: SourceTextModule) {
        self.get_mut(agent)
            .cyclic_fields
            .append_async_parent_module(module);
    }

    fn set_async_evaluation_done(self, agent: &mut Agent) {
        self.get_mut(agent)
            .cyclic_fields
            .set_async_evaluation_done();
    }

    fn top_level_capability(self, agent: &Agent) -> Option<PromiseCapability<'_>> {
        self.get(agent)
            .cyclic_fields
            .top_level_capability()
            .cloned()
            .unbind()
    }

    fn set_top_level_capability(self, agent: &mut Agent, capability: PromiseCapability) {
        self.get_mut(agent)
            .cyclic_fields
            .set_top_level_capability(capability)
    }
}

impl CyclicModuleMethods for SourceTextModule<'_> {
    /// ### [16.2.1.7.3.1 InitializeEnvironment ( )](https://tc39.es/ecma262/#sec-source-text-module-record-initialize-environment)
    ///
    /// The InitializeEnvironment concrete method of a Source Text Module
    /// Record module takes no arguments and returns either a normal
    /// completion containing unused or a throw completion.
    fn initialize_environment<'a>(
        self,
        agent: &mut Agent,
        gc: NoGcScope<'a, '_>,
    ) -> JsResult<'a, ()> {
        let module = self.bind(gc);
        // 1. For each ExportEntry Record e of module.[[IndirectExportEntries]], do
        for entry_index in 0..module.indirect_export_entries(agent).len() {
            let e = module.indirect_export_entries(agent)[entry_index];
            // a. Assert: e.[[ExportName]] is not null.
            // b. Let resolution be module.ResolveExport(e.[[ExportName]]).
            let resolution = module.resolve_export(agent, e.export_name, &mut vec![], gc);
            // c. If resolution is either null or ambiguous, throw a SyntaxError exception.
            if matches!(resolution, None | Some(ResolvedBinding::Ambiguous)) {
                return Err(agent.throw_exception_with_static_message(
                    ExceptionType::SyntaxError,
                    "ambiguous imports",
                    gc,
                ));
            }
            // d. Assert: resolution is a ResolvedBinding Record.
            debug_assert!(matches!(resolution, Some(ResolvedBinding::Resolved { .. })));
        }
        // 2. Assert: All named exports from module are resolvable.
        // 3. Let realm be module.[[Realm]].
        // 4. Assert: realm is not undefined.
        let realm = module.realm(agent, gc);
        // 5. Let env be NewModuleEnvironment(realm.[[GlobalEnv]]).
        let global_env = realm.global_env(agent, gc).unwrap();
        let env = new_module_environment(agent, Some(global_env.into()), gc);
        // 6. Set module.[[Environment]] to env.
        module.set_environment(agent, env);
        // 7. For each ImportEntry Record in of module.[[ImportEntries]], do
        for entry_index in 0..module.import_entries(agent).len() {
            let r#in = module.import_entries(agent)[entry_index];
            // a. Let importedModule be GetImportedModule(module, in.[[ModuleRequest]]).
            let imported_module = get_imported_module(agent, module, r#in.module_request, gc);
            // b. If in.[[ImportName]] is namespace-object, then
            let Some(import_name) = r#in.import_name else {
                // i. Let namespace be GetModuleNamespace(importedModule).
                let namespace = get_module_namespace(agent, imported_module, gc);
                // ii. Perform ! env.CreateImmutableBinding(in.[[LocalName]], true).
                env.create_immutable_binding(agent, r#in.local_name);
                // iii. Perform ! env.InitializeBinding(in.[[LocalName]], namespace).
                env.initialize_binding(agent, r#in.local_name, namespace.into());
                continue;
            };
            // c. Else,
            // i. Let resolution be importedModule.ResolveExport(in.[[ImportName]]).
            let resolution = imported_module.resolve_export(agent, import_name, &mut vec![], gc);
            // ii. If resolution is either null or ambiguous, throw a SyntaxError exception.
            let Some(ResolvedBinding::Resolved {
                module: resolution_module,
                binding_name: resolution_binding_name,
            }) = resolution
            else {
                return Err(agent.throw_exception_with_static_message(
                    ExceptionType::SyntaxError,
                    "resolution is null or ambiguous",
                    gc,
                ));
            };
            // iii. If resolution.[[BindingName]] is namespace, then
            let Some(resolution_binding_name) = resolution_binding_name else {
                // 1. Let namespace be GetModuleNamespace(resolution.[[Module]]).
                let namespace = get_module_namespace(agent, resolution_module, gc);
                // 2. Perform ! env.CreateImmutableBinding(in.[[LocalName]], true).
                env.create_immutable_binding(agent, r#in.local_name);
                // 3. Perform ! env.InitializeBinding(in.[[LocalName]], namespace).
                env.initialize_binding(agent, r#in.local_name, namespace.into());
                continue;
            };
            // iv. Else,
            // 1. Perform CreateImportBinding(env, in.[[LocalName]],
            //    resolution.[[Module]], resolution.[[BindingName]]).
            if resolution_module == module.into() {
                // NOTE: The module environment does not contain any binding
                // names whatsoever yet; this means that if we're trying to
                // import from the module itself then we'll not find any
                // binding to check that the target module will have a direct
                // binding for the binding name. We have to just trust that
                // that is the case here and create an indirect binding without
                // checking.
                create_indirect_import_binding(
                    agent,
                    env,
                    r#in.local_name,
                    resolution_module,
                    resolution_binding_name,
                );
            } else {
                create_import_binding(
                    agent,
                    env,
                    r#in.local_name,
                    resolution_module,
                    resolution_binding_name,
                    gc,
                );
            }
        }
        // 8. Let moduleContext be a new ECMAScript code execution context.
        let module_context = ExecutionContext {
            ecmascript_code: Some(ECMAScriptCodeEvaluationState {
                // 14. Set the LexicalEnvironment of moduleContext to
                //     module.[[Environment]].
                lexical_environment: env.unbind().into(),
                // 13. Set the VariableEnvironment of moduleContext to
                //     module.[[Environment]].
                variable_environment: env.unbind().into(),
                // 15. Set the PrivateEnvironment of moduleContext to null.
                private_environment: None,
                is_strict_mode: true,
                this_value: None,
                source_code: module.source_code(agent).unbind(),
            }),
            // 9. Set the Function of moduleContext to null.
            function: None,
            // 10. Assert: module.[[Realm]] is not undefined.
            // 11. Set the Realm of moduleContext to module.[[Realm]].
            realm: realm.unbind(),
            // 12. Set the ScriptOrModule of moduleContext to module.
            script_or_module: Some(ScriptOrModule::SourceTextModule(module.unbind())),
        };
        // 16. Set module.[[Context]] to moduleContext.
        // 17. Push moduleContext onto the execution context stack;
        //     moduleContext is now the running execution context.
        agent.push_execution_context(module_context);
        // 18. Let code be module.[[ECMAScriptCode]].
        let ModuleDeclarations {
            var_names,
            lex_declarations,
            create_default_export,
        } = module.get(agent).declarations.clone();
        // 19. Let varDeclarations be the VarScopedDeclarations of code.
        // 21. For each element d of varDeclarations, do
        {
            // 20. Let declaredVarNames be a new empty List.
            let mut declared_var_names = AHashSet::default();
            // a. For each element dn of the BoundNames of d, do
            for dn in var_names.iter() {
                // i. If declaredVarNames does not contain dn, then
                if declared_var_names.insert(dn) {
                    // 3. Append dn to declaredVarNames.
                    let dn = String::from_str(agent, dn, gc);
                    // 1. Perform ! env.CreateMutableBinding(dn, false).
                    env.create_mutable_binding(agent, dn, false);
                    // 2. Perform ! env.InitializeBinding(dn, undefined).
                    env.initialize_binding(&mut agent.heap.environments, dn, Value::Undefined);
                }
            }
        }
        // 22. Let lexDeclarations be the LexicallyScopedDeclarations of code.
        // 23. Let privateEnv be null.
        let private_env = None;
        // 24. For each element d of lexDeclarations, do
        {
            // a. For each element dn of the BoundNames of d, do
            for declaration in lex_declarations.iter() {
                let dn_string = String::from_str(agent, &declaration.name, gc);
                // i. If IsConstantDeclaration of d is true, then
                if declaration.is_const {
                    // 1. Perform ! env.CreateImmutableBinding(dn, true).
                    env.create_immutable_binding(&mut agent.heap.environments, dn_string);
                } else {
                    // 1. Perform ! env.CreateMutableBinding(dn, false).
                    env.create_mutable_binding(agent, dn_string, false);
                }
                // iii. If d is either a FunctionDeclaration, a
                //      GeneratorDeclaration, an AsyncFunctionDeclaration,
                //      or an AsyncGeneratorDeclaration, then
                if let Some((function_name, template)) = &declaration.function {
                    // 1. Let fo be InstantiateFunctionObject of d with arguments env and privateEnv.
                    let pk_name = match function_name {
                        Some(name) => PropertyKey::from_str(agent, name, gc),
                        None => PropertyKey::from(BUILTIN_STRING_MEMORY.default),
                    };
                    let fo = instantiate_ordinary_function_object_from_template(
                        agent,
                        pk_name,
                        template.bind(gc),
                        env.into(),
                        private_env,
                        gc,
                    );
                    // 2. Perform ! env.InitializeBinding(dn, fo).
                    env.initialize_binding(&mut agent.heap.environments, dn_string, fo.into());
                }
            }
            if create_default_export {
                env.create_immutable_binding(agent, BUILTIN_STRING_MEMORY._default_);
            }
        }
        // 25. Remove moduleContext from the execution context stack.
        agent.pop_execution_context();
        // 26. Return unused.
        Ok(())
    }

    fn bind_environment(self, agent: &mut Agent, gc: NoGcScope) {
        let module = self.bind(gc);
        let env = module
            .environment(agent, gc)
            .expect("Attempted to bind environment of unlinked module");
        for entry_index in 0..module.import_entries(agent).len() {
            let r#in = module.import_entries(agent)[entry_index];
            // NOTE: Spec-text from InitializeEnvironment to contrast with what
            // we're doing here.
            // a. Let importedModule be GetImportedModule(module, in.[[ModuleRequest]]).
            let imported_modules = get_imported_module(agent, module, r#in.module_request, gc);
            // b. If in.[[ImportName]] is namespace-object, then
            let Some(import_name) = r#in.import_name else {
                // i. Let namespace be GetModuleNamespace(importedModule).
                // ii. Perform ! env.CreateImmutableBinding(in.[[LocalName]], true).
                // iii. Perform ! env.InitializeBinding(in.[[LocalName]], namespace).
                continue;
            };
            // c. Else,
            // i. Let resolution be importedModule.ResolveExport(in.[[ImportName]]).
            let resolution = imported_modules.resolve_export(agent, import_name, &mut vec![], gc);
            // ii. If resolution is either null or ambiguous, throw a SyntaxError exception.
            let Some(ResolvedBinding::Resolved {
                module,
                binding_name,
            }) = resolution
            else {
                // Note: we've already thrown the SyntaxError earlier.
                unreachable!();
            };
            // iii. If resolution.[[BindingName]] is namespace, then
            let Some(binding_name) = binding_name else {
                // 1. Let namespace be GetModuleNamespace(resolution.[[Module]]).
                // 2. Perform ! env.CreateImmutableBinding(in.[[LocalName]], true).
                // 3. Perform ! env.InitializeBinding(in.[[LocalName]], namespace).
                continue;
            };
            // iv. Else,
            // 1. Perform CreateImportBinding(env, in.[[LocalName]], resolution.[[Module]], resolution.[[BindingName]]).
            initialize_import_binding(agent, env, r#in.local_name, module, binding_name, gc);
        }
    }

    /// ### [16.2.1.7.3.2 ExecuteModule ( \[ capability \] )](https://tc39.es/ecma262/#sec-source-text-module-record-execute-module)
    ///
    /// The ExecuteModule concrete method of a Source Text Module Record module
    /// takes optional argument capability (a PromiseCapability Record) and
    /// returns either a normal completion containing unused or a throw
    /// completion.
    fn execute_module<'a>(
        self,
        agent: &mut Agent,
        capability: Option<PromiseCapability>,
        mut gc: GcScope<'a, '_>,
    ) -> JsResult<'a, ()> {
        let module = self.bind(gc.nogc());
        let capability = capability.bind(gc.nogc());

        let mut id = 0;
        ndt::module_evaluation_start!(|| {
            id = create_id(agent, module);
            id
        });

        // 0. Bind module environment.
        // Note: this is a custom step that enables certain optimisations of
        // import binding value lookups.
        module.bind_environment(agent, gc.nogc());

        // 1. Let moduleContext be a new ECMAScript code execution context.
        // 5. Assert: module has been linked and declarations in its module
        //    environment have been instantiated.
        let environment = module
            .environment(agent, gc.nogc())
            .expect("Attempted to execute unlinked module");
        let source_code = module.source_code(agent);
        let module_context = ExecutionContext {
            ecmascript_code: Some(ECMAScriptCodeEvaluationState {
                // 7. Set the LexicalEnvironment of moduleContext to
                //    module.[[Environment]].
                lexical_environment: environment.unbind().into(),
                // 6. Set the VariableEnvironment of moduleContext to
                //    module.[[Environment]].
                variable_environment: environment.unbind().into(),
                private_environment: None,
                is_strict_mode: true,
                this_value: None,
                source_code: source_code.unbind(),
            }),
            // 2. Set the Function of moduleContext to null.
            function: None,
            // 3. Set the Realm of moduleContext to module.[[Realm]].
            realm: module.realm(agent, gc.nogc()).unbind(),
            // 4. Set the ScriptOrModule of moduleContext to module.
            script_or_module: Some(module.unbind().into()),
        };

        // 8. Suspend the running execution context.
        // 9. If module.[[HasTLA]] is false, then
        let result = if !module.has_tla(agent) {
            // a. Assert: capability is not present.
            assert!(capability.is_none());
            // b. Push moduleContext onto the execution context stack;
            //    moduleContext is now the running execution context.
            agent.push_execution_context(module_context);
            // c. Let result be Completion(Evaluation of
            //    module.[[ECMAScriptCode]]).
            let bytecode = module
                .take_ecmascript_code(agent)
                .bind(gc.nogc())
                .scope(agent, gc.nogc());
            let result = Vm::execute(agent, bytecode.clone(), None, gc.reborrow())
                .into_js_result()
                .unbind()
                .bind(gc.into_nogc());
            // d. Suspend moduleContext and remove it from the execution
            //    context stack.
            agent.pop_execution_context();
            // e. Resume the context that is now on the top of the execution
            //    context stack as the running execution context.
            // f. If result is an abrupt completion, then
            // i. Return ? result.
            result.map(|_| ())
        } else {
            // 10. Else,
            // a. Assert: capability is a PromiseCapability Record.
            let Some(capability) = capability else {
                unreachable!()
            };
            // b. Perform AsyncBlockStart(capability, module.[[ECMAScriptCode]], moduleContext).
            async_module_start(
                agent,
                capability.unbind(),
                module.unbind(),
                module_context,
                gc,
            );
            Ok(())
        };

        ndt::module_evaluation_done!(|| id);

        // 11. Return unused.
        result
    }
}

#[inline(never)]
fn create_id(agent: &Agent, module: SourceTextModule) -> u64 {
    u64::from(module.get(agent).source_code.get_index_u32())
}

fn async_module_start(
    agent: &mut Agent,
    promise_capability: PromiseCapability,
    module: SourceTextModule,
    async_context: ExecutionContext,
    mut gc: GcScope,
) {
    let promise_capability = promise_capability.bind(gc.nogc());
    let module = module.bind(gc.nogc());
    let scoped_module = module.scope(agent, gc.nogc());
    let promise = promise_capability.promise().scope(agent, gc.nogc());

    // 3. Set the code evaluation state of asyncContext such that when
    //    evaluation is resumed for that execution context, closure will be
    //    called with no arguments.
    let bytecode = module
        .take_ecmascript_code(agent)
        .bind(gc.nogc())
        .scope(agent, gc.nogc());
    // 4. Push asyncContext onto the execution context stack; asyncContext is
    //    now the running execution context.
    agent.push_execution_context(async_context);
    // 5. Resume the suspended evaluation of asyncContext. Let result be the
    //    value returned by the resumed computation.
    let result = Vm::execute(agent, bytecode.clone(), None, gc.reborrow())
        .unbind()
        .bind(gc.nogc());

    // AsyncBlockStart will run the module until it returns, throws or
    // gets suspended with an await.
    match result {
        ExecutionResult::Return(result) => {
            let _ = agent.pop_execution_context().unwrap();
            let promise = {
                let _ = bytecode.take(agent);
                let promise = promise.take(agent).bind(gc.nogc());
                let _ = scoped_module.take(agent);
                promise
            };
            let result = result.unbind().bind(gc.nogc());
            let promise_capability = PromiseCapability::from_promise(promise, true);
            // [27.7.5.2 AsyncBlockStart ( promiseCapability, asyncBody, asyncContext )](https://tc39.es/ecma262/#sec-asyncblockstart)
            // 2. e. If result is a normal completion, then
            //       i. Perform ! Call(promiseCapability.[[Resolve]], undefined, « undefined »).
            //    f. Else if result is a return completion, then
            //       i. Perform ! Call(promiseCapability.[[Resolve]], undefined, « result.[[Value]] »).
            promise_capability.resolve_or_defer(agent, result, gc.nogc());
        }
        ExecutionResult::Throw(err) => {
            let _ = agent.pop_execution_context().unwrap();
            let promise = {
                let _ = bytecode.take(agent);
                let promise = promise.take(agent).bind(gc.nogc());
                let _ = scoped_module.take(agent);
                promise
            };
            let err = err.unbind().bind(gc.nogc());
            let promise_capability = PromiseCapability::from_promise(promise, true);
            // [27.7.5.2 AsyncBlockStart ( promiseCapability, asyncBody, asyncContext )](https://tc39.es/ecma262/#sec-asyncblockstart)
            // 2. g. i. Assert: result is a throw completion.
            //       ii. Perform ! Call(promiseCapability.[[Reject]], undefined, « result.[[Value]] »).
            promise_capability.reject(agent, err.value(), gc.nogc());
        }
        ExecutionResult::Await {
            vm,
            promise: resolve_promise,
        } => {
            let async_context = agent.pop_execution_context().unwrap();
            let (bytecode, promise, module) = {
                let bytecode = bytecode.take(agent).bind(gc.nogc());
                let promise = promise.take(agent).bind(gc.nogc());
                let module = scoped_module.take(agent).bind(gc.nogc());
                (bytecode, promise, module)
            };
            let promise_capability = PromiseCapability::from_promise(promise, true);
            let handler = agent
                .heap
                .create(AwaitReactionRecord {
                    vm: Some(vm),
                    async_executable: Some(module.into()),
                    execution_context: Some(async_context),
                    return_promise_capability: promise_capability,
                })
                .scope(agent, gc.nogc());

            // [27.7.5.3 Await ( value )](https://tc39.es/ecma262/#await)
            // `handler` corresponds to the `fulfilledClosure` and `rejectedClosure` functions,
            // which resume execution of the function.
            // 2. Let promise be ? PromiseResolve(%Promise%, value).

            module.set_executable(agent, bytecode);

            // SAFETY: handler is not shared.
            let handler = PromiseReactionHandler::Await(handler.take(agent).bind(gc.nogc()));

            // 7. Perform PerformPromiseThen(promise, onFulfilled, onRejected).
            inner_promise_then(
                agent,
                resolve_promise.unbind(),
                handler,
                handler,
                None,
                gc.nogc(),
            );
        }
        ExecutionResult::Yield { .. } => unreachable!(),
    }
    //}
}

/// ### [16.2.1.7.1 ParseModule ( sourceText, realm, hostDefined )](https://tc39.es/ecma262/#sec-parsemodule)
///
/// This function parses the `source_text` as an ECMAScript module and returns
/// the resulting [`SourceTextModule`] or error diagnostics. To then execute the
/// module code, use the [`Agent::run_module`] function.
///
/// [`SourceTextModule`]: SourceTextModule
/// [`Agent::run_module`]: crate::ecmascript::Agent::run_module
pub fn parse_module<'a>(
    agent: &mut Agent,
    source_text: String,
    realm: Realm,
    host_defined: Option<HostDefined>,
    gc: NoGcScope<'a, '_>,
) -> Result<SourceTextModule<'a>, Vec<OxcDiagnostic>> {
    let realm = realm.bind(gc);
    // 1. Let body be ParseText(sourceText, Module).
    // 2. If body is a List of errors, return body.
    SourceCode::parse_source(
        agent,
        source_text,
        SourceCodeType::Module,
        #[cfg(feature = "typescript")]
        true,
        gc,
        |agent, parsed| parse_module_body(agent, parsed, realm.unbind(), host_defined, gc),
    )
}

/// Steps 3 to 12 of ParseModule, run while the parsed body lives.
fn parse_module_body<'a>(
    agent: &mut Agent,
    parsed: ParseResult<'_, 'a>,
    realm: Realm,
    host_defined: Option<HostDefined>,
    gc: NoGcScope<'a, '_>,
) -> SourceTextModule<'a> {
    let realm = realm.bind(gc);
    let ParseResult {
        source_code,
        body,
        directives: _,
        scoping,
        nodes,
        is_strict: _,
    } = parsed;
    let declarations = ModuleDeclarations::new(agent, body, source_code, scoping, nodes, gc);
    let executable = Executable::compile_module(agent, body, source_code, scoping, nodes, gc);

    // 3. Let requestedModules be the ModuleRequests of body.
    let mut requested_modules = vec![];
    // 4. Let importEntries be the ImportEntries of body.
    let mut import_entries: Vec<ImportEntryRecord> = vec![];
    // 5. Let importedBoundNames be ImportedLocalNames(importEntries).
    let mut imported_bound_names = AHashSet::default();
    for ee in body.iter() {
        match ee {
            ast::Statement::ImportDeclaration(ee) => {
                #[cfg(feature = "typescript")]
                if ee.import_kind.is_type() {
                    continue;
                }
                let module_request =
                    ModuleRequest::new(agent, &ee.source.value, ee.with_clause.as_deref(), gc);
                requested_modules.push(module_request);
                let Some(specifiers) = &ee.specifiers else {
                    continue;
                };
                for specifier in specifiers {
                    match specifier {
                        ast::ImportDeclarationSpecifier::ImportSpecifier(specifier) => {
                            #[cfg(feature = "typescript")]
                            if specifier.import_kind.is_type() {
                                continue;
                            }
                            let imported = specifier.imported.name().as_str();
                            let import_name = String::from_str(agent, imported, gc);
                            let local_name = specifier.local.name.as_str();
                            imported_bound_names.insert(local_name);
                            let local_name = if imported == local_name {
                                import_name
                            } else {
                                String::from_str(agent, local_name, gc)
                            };
                            import_entries.push(ImportEntryRecord {
                                module_request,
                                import_name: Some(import_name),
                                local_name,
                            })
                        }
                        ast::ImportDeclarationSpecifier::ImportDefaultSpecifier(specifier) => {
                            let local_name = specifier.local.name.as_str();
                            imported_bound_names.insert(local_name);
                            let local_name = String::from_str(agent, local_name, gc);
                            import_entries.push(ImportEntryRecord {
                                module_request,
                                import_name: Some(BUILTIN_STRING_MEMORY.default),
                                local_name,
                            })
                        }
                        ast::ImportDeclarationSpecifier::ImportNamespaceSpecifier(specifier) => {
                            let local_name = specifier.local.name.as_str();
                            imported_bound_names.insert(local_name);
                            let local_name = String::from_str(agent, local_name, gc);
                            import_entries.push(ImportEntryRecord {
                                module_request,
                                import_name: None,
                                local_name,
                            })
                        }
                    };
                }
            }
            ast::Statement::ExportAllDeclaration(_)
            | ast::Statement::ExportDefaultDeclaration(_)
            | ast::Statement::ExportNamedDeclaration(_) => {}
            ast::Statement::TSExportAssignment(_)
            | ast::Statement::TSNamespaceExportDeclaration(_) => unreachable!(),
            _ => continue,
        }
    }
    // 6. Let indirectExportEntries be a new empty List.
    let mut indirect_export_entries = vec![];
    // 7. Let localExportEntries be a new empty List.
    let mut local_export_entries = vec![];
    // 8. Let starExportEntries be a new empty List.
    let mut star_export_entries = vec![];
    // 9. Let exportEntries be the ExportEntries of body.
    // 10. For each ExportEntry Record ee of exportEntries, do
    for ee in body.iter() {
        match ee {
            // a. If ee.[[ModuleRequest]] is null, then
            ast::Statement::ExportDefaultDeclaration(ee) => {
                match &ee.declaration {
                    ast::ExportDefaultDeclarationKind::FunctionDeclaration(ee) => {
                        // ExportDeclaration : export default HoistableDeclaration
                        // 1. Let names be the BoundNames of HoistableDeclaration.
                        // 2. Let localName be the sole element of names.
                        if let Some(local_name) = ee.id.as_ref() {
                            let local_name_str = local_name.name.as_str();
                            let local_name = String::from_str(agent, local_name_str, gc);
                            // i. If importedBoundNames does not contain ee.[[LocalName]], then
                            if !imported_bound_names.contains(local_name_str) {
                                // 1. Append ee to localExportEntries.
                                // 3. Return a List whose sole element is a new ExportEntry Record {
                                local_export_entries.push(LocalExportEntryRecord {
                                    // [[ExportName]]: "default"
                                    export_name: BUILTIN_STRING_MEMORY.default,
                                    // [[ModuleRequest]]: null,
                                    // [[ImportName]]: null,
                                    // [[LocalName]]: localName,
                                    local_name,
                                });
                                // }.
                            } else {
                                // ii. Else,
                                // 1. Let ie be the element of importEntries whose [[LocalName]] is ee.[[LocalName]].
                                let ie = import_entries
                                    .iter()
                                    .find(|element| element.local_name == local_name)
                                    .unwrap();
                                // 2. If ie.[[ImportName]] is not namespace-object, then
                                if let Some(import_name) = ie.import_name {
                                    // a. NOTE: This is a re-export of a single name.
                                    // b. Append the ExportEntry Record {
                                    indirect_export_entries.push(IndirectExportEntryRecord {
                                        // [[ModuleRequest]]: ie.[[ModuleRequest]],
                                        module_request: ie.module_request,
                                        // [[ImportName]]: ie.[[ImportName]],
                                        import_name: Some(import_name),
                                        // [[ExportName]]: ee.[[ExportName]]
                                        export_name: BUILTIN_STRING_MEMORY.default,
                                        // [[LocalName]]: null,
                                    });
                                    // } to indirectExportEntries.
                                } else {
                                    // 3. Else,
                                    // a. NOTE: This is a re-export of an imported module namespace object.
                                    // b. Append ee to localExportEntries.
                                    // 3. Return a List whose sole element is a new ExportEntry Record {
                                    local_export_entries.push(LocalExportEntryRecord {
                                        // [[ExportName]]: "default"
                                        export_name: BUILTIN_STRING_MEMORY.default,
                                        // [[ModuleRequest]]: null,
                                        // [[ImportName]]: null,
                                        // [[LocalName]]: localName,
                                        local_name,
                                    });
                                    // }.
                                    continue;
                                };
                            }
                        } else {
                            // Note: ImportedBoundNames never contains "*default*".
                            // 3. Return a List whose sole element is a new ExportEntry Record {
                            local_export_entries.push(LocalExportEntryRecord {
                                // [[ExportName]]: "default"
                                export_name: BUILTIN_STRING_MEMORY.default,
                                // [[ModuleRequest]]: null,
                                // [[ImportName]]: null,
                                // [[LocalName]]: localName,
                                local_name: BUILTIN_STRING_MEMORY._default_,
                            });
                            // }.
                        };
                    }
                    ast::ExportDefaultDeclarationKind::ClassDeclaration(ee) => {
                        // ExportDeclaration : export default ClassDeclaration
                        // 1. Let names be the BoundNames of ClassDeclaration.
                        // 2. Let localName be the sole element of names.
                        let local_name = ee
                            .id
                            .as_ref()
                            .map_or(BUILTIN_STRING_MEMORY._default_.bind(gc), |local_name| {
                                String::from_str(agent, local_name.name.as_str(), gc)
                            });
                        // 3. Return a List whose sole element is a new ExportEntry Record {
                        local_export_entries.push(LocalExportEntryRecord {
                            // [[ExportName]]: "default"
                            export_name: BUILTIN_STRING_MEMORY.default,
                            // [[ModuleRequest]]: null,
                            // [[ImportName]]: null,
                            // [[LocalName]]: localName,
                            local_name,
                        });
                        // }.
                    }
                    ast::ExportDefaultDeclarationKind::TSInterfaceDeclaration(_) => {}
                    _ => {
                        // ExportDeclaration : export default AssignmentExpression ;
                        // 1. Let entry be the ExportEntry Record {
                        local_export_entries.push(LocalExportEntryRecord {
                            // [[ModuleRequest]]: null,
                            // [[ImportName]]: null,
                            // [[LocalName]]: "*default*",
                            local_name: BUILTIN_STRING_MEMORY._default_,
                            // [[ExportName]]: "default"
                            export_name: BUILTIN_STRING_MEMORY.default,
                        });
                        // }.
                    }
                }
            }
            ast::Statement::ExportNamedDeclaration(ee) => {
                if let Some(source) = &ee.source {
                    // export { a, b as c } from "source";
                    //  ExportSpecifier : ModuleExportName
                    //  ExportSpecifier : ModuleExportName as ModuleExportName
                    let module_request =
                        ModuleRequest::new(agent, &source.value, ee.with_clause.as_deref(), gc);
                    requested_modules.push(module_request);
                    debug_assert!(ee.declaration.is_none());
                    for entry in ee.specifiers.iter() {
                        // 1. Let sourceName be the StringValue of the first ModuleExportName.
                        let source_name = String::from_str(agent, entry.local.name().as_str(), gc);
                        // 2. Let exportName be the StringValue of the second ModuleExportName.
                        let export_name = if entry.local.name() == entry.exported.name() {
                            source_name
                        } else {
                            String::from_str(agent, entry.exported.name().as_str(), gc)
                        };
                        // a. Let localName be null.
                        // b. Let importName be sourceName.
                        let import_name = source_name;
                        // 4. Return a List whose sole element is a new ExportEntry Record {
                        indirect_export_entries.push(IndirectExportEntryRecord {
                            // [[ModuleRequest]]: module,
                            module_request,
                            // [[ImportName]]: importName,
                            import_name: Some(import_name),
                            // [[LocalName]]: localName,
                            // [[ExportName]]: export_name
                            export_name,
                        });
                        // }.
                    }
                } else {
                    // export { a, b as c };
                    // export var d;
                    // export let e;
                    // export const f;
                    // export function g() {}
                    // export class H {}
                    //  ExportDeclaration : export Declaration
                    //  ExportDeclaration : export VariableStatement
                    if let Some(decl) = &ee.declaration {
                        // 1. Let entries be a new empty List.
                        // 2. Let names be the BoundNames of Declaration.
                        // 2. Let names be the BoundNames of VariableStatement.
                        // 3. For each element name of names, do
                        decl.bound_names(&mut |name| {
                            let name = String::from_str(agent, name.name.as_str(), gc);
                            // a. Append the ExportEntry Record {
                            local_export_entries.push(LocalExportEntryRecord {
                                // [[ModuleRequest]]: null,
                                // [[ImportName]]: null,
                                // [[LocalName]]: name,
                                local_name: name,
                                // [[ExportName]]: name
                                export_name: name,
                            });
                            // } to entries.
                        });
                        // 4. Return entries.
                    } else {
                        for entry in ee.specifiers.iter() {
                            // 1. Let sourceName be the StringValue of the first ModuleExportName.
                            let source_name =
                                String::from_str(agent, entry.local.name().as_str(), gc);
                            // 2. Let exportName be the StringValue of the second ModuleExportName.
                            let export_name = if entry.local.name() == entry.exported.name() {
                                source_name
                            } else {
                                String::from_str(agent, entry.exported.name().as_str(), gc)
                            };
                            // a. Let localName be sourceName.
                            let local_name = source_name;
                            // b. Let importName be null.
                            // 4. Return a List whose sole element is a new ExportEntry Record {
                            local_export_entries.push(LocalExportEntryRecord {
                                // [[ModuleRequest]]: module,
                                // [[ImportName]]: importName,
                                // [[LocalName]]: localName,
                                local_name,
                                // [[ExportName]]: exportName
                                export_name,
                            });
                            // }.
                        }
                    }
                }
            }
            ast::Statement::ExportAllDeclaration(ee) => {
                if let Some(exported) = &ee.exported {
                    // c. Else,
                    // i. Append ee to indirectExportEntries.
                    // export * as ns from "foo";
                    let module_request =
                        ModuleRequest::new(agent, &ee.source.value, ee.with_clause.as_deref(), gc);
                    requested_modules.push(module_request);
                    indirect_export_entries.push(IndirectExportEntryRecord {
                        export_name: String::from_str(agent, exported.name().as_str(), gc),
                        module_request,
                        import_name: None,
                    });
                } else {
                    // b. Else if ee.[[ImportName]] is all-but-default, then
                    // i. Assert: ee.[[ExportName]] is null.
                    // ii. Append ee to starExportEntries.
                    let module_request =
                        ModuleRequest::new(agent, &ee.source.value, ee.with_clause.as_deref(), gc);
                    requested_modules.push(module_request);
                    star_export_entries.push(module_request);
                }
            }
            ast::Statement::ImportDeclaration(_) => {}
            ast::Statement::TSExportAssignment(_)
            | ast::Statement::TSNamespaceExportDeclaration(_) => unreachable!(),
            _ => continue,
        }
    }

    // 11. Let async be body Contains await.
    let r#async = Contains::contains(body, ContainsSymbol::Await);
    // 12. Return Source Text Module Record {
    agent
        .heap
        .create(SourceTextModuleRecord {
            // [[Realm]]: realm,
            // [[Environment]]: empty,
            // [[Namespace]]: empty,
            // [[HostDefined]]: hostDefined,
            abstract_fields: AbstractModuleRecord::new(realm, host_defined),
            // [[CycleRoot]]: empty,
            // [[HasTLA]]: async,
            // [[AsyncEvaluationOrder]]: unset,
            // [[TopLevelCapability]]: empty,
            // [[AsyncParentModules]]: « »,
            // [[PendingAsyncDependencies]]: empty,
            // [[Status]]: new,
            // [[EvaluationError]]: empty,
            // [[RequestedModules]]: requestedModules,
            // [[LoadedModules]]: « »,
            // [[DFSIndex]]: empty,
            // [[DFSAncestorIndex]]: empty
            cyclic_fields: CyclicModuleRecord::new(r#async, requested_modules.into_boxed_slice()),
            // [[ECMAScriptCode]]: body,
            executable: Some(executable.unbind()),
            declarations,
            compiled_bytecode: None,
            // [[Context]]: empty,
            context: Default::default(),
            // [[ImportMeta]]: empty,
            import_meta: Default::default(),
            // [[ImportEntries]]: importEntries,
            import_entries: import_entries.unbind().into_boxed_slice(),
            // [[LocalExportEntries]]: localExportEntries,
            local_export_entries: local_export_entries.unbind().into_boxed_slice(),
            // [[IndirectExportEntries]]: indirectExportEntries,
            indirect_export_entries: indirect_export_entries.unbind().into_boxed_slice(),
            // [[StarExportEntries]]: starExportEntries,
            star_export_entries: star_export_entries.unbind().into_boxed_slice(),

            source_code,
        })
        .unbind()
        .bind(gc)
    // }.
}

/// What InitializeEnvironment needs from a module body, collected when the
/// module is parsed.
#[derive(Debug, Default, Clone)]
pub(crate) struct ModuleDeclarations {
    /// The BoundNames of VarScopedDeclarations, in order.
    var_names: Box<[Box<str>]>,
    /// The BoundNames of LexicallyScopedDeclarations, in order.
    lex_declarations: Box<[ModuleLexicalDeclaration]>,
    /// LexicallyScopedDeclarations contains `export default`
    /// AssignmentExpression.
    create_default_export: bool,
}

#[derive(Debug, Clone)]
struct ModuleLexicalDeclaration {
    name: Box<str>,
    /// IsConstantDeclaration of the declaration.
    is_const: bool,
    /// The declaration is a function declaration: the name SetFunctionName
    /// gives it (None is "default") and its compiled code.
    function: Option<(Option<Box<str>>, FunctionTemplate<'static>)>,
}

impl ModuleDeclarations {
    fn new<'s>(
        agent: &mut Agent,
        body: &'s [ast::Statement<'s>],
        source_code: SourceCode,
        scoping: &'s Scoping,
        nodes: &'s AstNodes<'s>,
        gc: NoGcScope,
    ) -> Self {
        let mut var_names = vec![];
        body.var_scoped_declarations(&mut |d| {
            let cb = &mut |dn: &ast::BindingIdentifier| var_names.push(Box::from(dn.name.as_str()));
            match d {
                VarScopedDeclaration::Variable(d) => d.id.bound_names(cb),
                VarScopedDeclaration::Function(d) => d.bound_names(cb),
            }
        });
        let mut declarations: Vec<(Box<str>, bool, Option<&'s ast::Function<'s>>)> = vec![];
        let mut create_default_export = false;
        body.lexically_scoped_declarations(&mut |d| {
            let is_const = d.is_const();
            let function = if let LexicallyScopedDeclaration::Function(f) = d {
                Some(f)
            } else {
                None
            };
            let cb = &mut |dn: &ast::BindingIdentifier| {
                declarations.push((Box::from(dn.name.as_str()), is_const, function))
            };
            match d {
                LexicallyScopedDeclaration::Variable(v) => v.id.bound_names(cb),
                LexicallyScopedDeclaration::Function(f) => f.bound_names(cb),
                LexicallyScopedDeclaration::Class(c) => c.bound_names(cb),
                #[cfg(feature = "typescript")]
                LexicallyScopedDeclaration::TSEnum(e) => e.id.bound_names(cb),
                LexicallyScopedDeclaration::DefaultExport => create_default_export = true,
            }
        });
        let lex_declarations = declarations
            .into_iter()
            .map(|(name, is_const, function)| {
                let function = function.map(|f| {
                    let ast = FunctionAstRef::from(f);
                    // Module code is strict.
                    let executable = Executable::compile_function_body(
                        agent,
                        CompileFunctionBodyData {
                            ast,
                            source_code,
                            scoping,
                            nodes,
                            is_strict: true,
                            is_lexical: false,
                        },
                        gc,
                    );
                    (
                        f.id.as_ref().map(|id| Box::from(id.name.as_str())),
                        FunctionTemplate::from_ast(ast, Some(executable)).unbind(),
                    )
                });
                ModuleLexicalDeclaration {
                    name,
                    is_const,
                    function,
                }
            })
            .collect();
        Self {
            var_names: var_names.into_boxed_slice(),
            lex_declarations,
            create_default_export,
        }
    }
}

impl HeapMarkAndSweep for ModuleDeclarations {
    fn mark_values(&self, queues: &mut WorkQueues) {
        for declaration in self.lex_declarations.iter() {
            if let Some((_, template)) = &declaration.function {
                template.mark_values(queues);
            }
        }
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        for declaration in self.lex_declarations.iter_mut() {
            if let Some((_, template)) = &mut declaration.function {
                template.sweep_values(compactions);
            }
        }
    }
}

impl From<SourceTextModule<'_>> for HeapRootData {
    fn from(value: SourceTextModule<'_>) -> Self {
        HeapRootData::SourceTextModule(value.unbind())
    }
}

impl TryFrom<HeapRootData> for SourceTextModule<'_> {
    type Error = ();

    fn try_from(value: HeapRootData) -> Result<Self, Self::Error> {
        match value {
            HeapRootData::SourceTextModule(v) => Ok(v),
            _ => Err(()),
        }
    }
}

impl<'a> CreateHeapData<SourceTextModuleRecord<'a>, SourceTextModule<'a>> for Heap {
    fn create(&mut self, data: SourceTextModuleRecord<'a>) -> SourceTextModule<'a> {
        let index = u32::try_from(self.source_text_module_records.len())
            .expect("SourceTextModuleRecord count overflowed");
        self.source_text_module_records.push(data.unbind());
        self.alloc_counter += core::mem::size_of::<SourceTextModuleRecord<'static>>();
        SourceTextModule(index, PhantomData)
    }
}

impl HeapMarkAndSweep for SourceTextModule<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        queues.source_text_module_records.push(*self);
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        compactions
            .source_text_module_records
            .shift_u32_index(&mut self.0);
    }
}

impl HeapMarkAndSweep for SourceTextModuleRecord<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        let Self {
            abstract_fields,
            cyclic_fields,
            executable,
            declarations,
            compiled_bytecode,
            context: _,
            import_meta,
            import_entries,
            local_export_entries,
            indirect_export_entries,
            star_export_entries: _,
            source_code,
        } = self;
        executable.mark_values(queues);
        declarations.mark_values(queues);
        compiled_bytecode.mark_values(queues);
        abstract_fields.mark_values(queues);
        cyclic_fields.mark_values(queues);
        import_meta.mark_values(queues);
        source_code.mark_values(queues);
        import_entries.mark_values(queues);
        local_export_entries.mark_values(queues);
        indirect_export_entries.mark_values(queues);
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        let Self {
            abstract_fields,
            cyclic_fields,
            executable,
            declarations,
            compiled_bytecode,
            context: _,
            import_meta,
            import_entries,
            local_export_entries,
            indirect_export_entries,
            star_export_entries: _,
            source_code,
        } = self;
        executable.sweep_values(compactions);
        declarations.sweep_values(compactions);
        compiled_bytecode.sweep_values(compactions);
        abstract_fields.sweep_values(compactions);
        cyclic_fields.sweep_values(compactions);
        import_meta.sweep_values(compactions);
        source_code.sweep_values(compactions);
        import_entries.sweep_values(compactions);
        local_export_entries.sweep_values(compactions);
        indirect_export_entries.sweep_values(compactions);
    }
}

impl HeapMarkAndSweep for ImportEntryRecord<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        let Self {
            module_request: _,
            import_name,
            local_name,
        } = self;
        import_name.mark_values(queues);
        local_name.mark_values(queues);
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        let Self {
            module_request: _,
            import_name,
            local_name,
        } = self;
        import_name.sweep_values(compactions);
        local_name.sweep_values(compactions);
    }
}

impl HeapMarkAndSweep for LocalExportEntryRecord<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        let Self {
            export_name,
            local_name,
        } = self;
        export_name.mark_values(queues);
        local_name.mark_values(queues);
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        let Self {
            export_name,
            local_name,
        } = self;
        export_name.sweep_values(compactions);
        local_name.sweep_values(compactions);
    }
}

impl HeapMarkAndSweep for IndirectExportEntryRecord<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        let Self {
            export_name,
            module_request: _,
            import_name,
        } = self;
        export_name.mark_values(queues);
        import_name.mark_values(queues);
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        let Self {
            export_name,
            module_request: _,
            import_name,
        } = self;
        export_name.sweep_values(compactions);
        import_name.sweep_values(compactions);
    }
}

impl HeapMarkAndSweep for ModuleRequestRecord<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        let Self {
            specifier,
            attributes,
            hash: _,
        } = self;
        specifier.mark_values(queues);
        if let Some(attributes) = attributes {
            for attr in attributes {
                attr.key.mark_values(queues);
                attr.value.mark_values(queues);
            }
        }
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        let Self {
            specifier,
            attributes,
            hash: _,
        } = self;
        specifier.sweep_values(compactions);
        if let Some(attributes) = attributes {
            for attr in attributes {
                attr.key.sweep_values(compactions);
                attr.value.sweep_values(compactions);
            }
        }
    }
}

#[derive(Debug)]
pub(crate) struct SourceTextModuleHeap(pub(crate) Vec<SourceTextModuleRecord<'static>>);

impl Deref for SourceTextModuleHeap {
    type Target = Vec<SourceTextModuleRecord<'static>>;

    fn deref(&self) -> &Self::Target {
        &self.0
    }
}

impl DerefMut for SourceTextModuleHeap {
    fn deref_mut(&mut self) -> &mut Self::Target {
        &mut self.0
    }
}

impl AsRef<SourceTextModuleHeap> for SourceTextModuleHeap {
    fn as_ref(&self) -> &SourceTextModuleHeap {
        self
    }
}

impl AsMut<SourceTextModuleHeap> for SourceTextModuleHeap {
    fn as_mut(&mut self) -> &mut SourceTextModuleHeap {
        self
    }
}

#[doc(hidden)]
impl AsRef<SourceTextModuleHeap> for Agent {
    fn as_ref(&self) -> &SourceTextModuleHeap {
        &self.heap.source_text_module_records
    }
}

#[doc(hidden)]
impl AsMut<SourceTextModuleHeap> for Agent {
    fn as_mut(&mut self) -> &mut SourceTextModuleHeap {
        &mut self.heap.source_text_module_records
    }
}

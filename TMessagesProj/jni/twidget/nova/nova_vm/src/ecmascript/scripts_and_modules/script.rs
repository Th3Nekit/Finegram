// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

//! ## [16.1 Scripts](https://tc39.es/ecma262/#sec-scripts)

use crate::{
    ecmascript::{
        AbstractModule, Agent, BUILTIN_STRING_MEMORY, CompileFunctionBodyData, ECMAScriptCode,
        Environment, ExceptionType, ExecutionContext, FunctionAstRef, FunctionTemplate,
        GlobalEnvironment, JsResult, LexicallyScopedDeclaration, LoadedModules, ModuleRequest,
        ParseResult, PropertyLookupCache, Realm, ScriptOrModule, SourceCode, SourceCodeType,
        String, Value, VarScopedDeclaration, instantiate_ordinary_function_object_from_template,
        script_lexically_declared_names, script_lexically_scoped_declarations,
        script_var_declared_names, script_var_scoped_declarations,
    },
    engine::{Bindable, Executable, GcScope, NoGcScope, Scopable, Vm},
    heap::{
        ArenaAccess, ArenaAccessMut, BaseIndex, CompactionLists, CreateHeapData, Heap,
        HeapIndexHandle, HeapMarkAndSweep, WorkQueues, arena_vec_access, index_handle,
    },
    ndt,
};
use crate::hashing::AHashSet;
use core::any::Any;
use oxc_ast::ast;
use oxc_diagnostics::OxcDiagnostic;
use oxc_ecmascript::BoundNames;
use oxc_semantic::{AstNodes, Scoping};
use std::rc::Rc;

mod compiled_script;

pub use compiled_script::{CompiledScript, CompiledScriptError};

/// Host defined data for an ECMAScript Agent, Script, or Module.
pub type HostDefined = Rc<dyn Any>;

/// ## [16.1 Scripts](https://tc39.es/ecma262/#sec-scripts)
///
/// Scripts are the most common way of executing synchronous JavaScript code. A
/// _Script_ can be created by parsing a source [`String`] using the
/// [`parse_script`] function, and Script can then be run using the
/// [`script_evaluation`] function.
///
/// Consider favouring [ECMAScript Modules] instead whenever possible.
///
/// [`String`]: crate::ecmascript::String
/// [`parse_script`]: crate::ecmascript::parse_script
/// [`script_evaluation`]: crate::ecmascript::script_evaluation
/// [ECMAScript Modules]: crate::ecmascript::SourceTextModule
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
#[repr(transparent)]
pub struct Script<'a>(BaseIndex<'a, ScriptRecord<'static>>);
index_handle!(Script);
arena_vec_access!(Script, 'a, ScriptRecord, scripts);

impl core::fmt::Debug for Script<'_> {
    fn fmt(&self, f: &mut core::fmt::Formatter<'_>) -> core::fmt::Result {
        write!(f, "Script({:?})", self.get_index_u32())
    }
}

impl Script<'_> {
    /// ### \[\[Realm]]
    pub(crate) fn realm<'a>(self, agent: &Agent, gc: NoGcScope<'a, '_>) -> Realm<'a> {
        self.get(agent).realm.bind(gc)
    }

    /// \[\[\HostDefined]]
    pub(crate) fn host_defined(self, agent: &Agent) -> Option<HostDefined> {
        self.get(agent).host_defined.clone()
    }

    pub(crate) fn insert_loaded_module(
        self,
        agent: &mut Agent,
        request: ModuleRequest,
        module: AbstractModule,
    ) {
        let requests = &agent.heap.module_request_records;
        self.get_mut(&mut agent.heap.scripts)
            .loaded_modules
            .insert_loaded_module(requests, request, module);
    }
}

impl HeapMarkAndSweep for Script<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        queues.scripts.push(*self);
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        compactions.scripts.shift_index(&mut self.0);
    }
}

impl<'a> CreateHeapData<ScriptRecord<'a>, Script<'a>> for Heap {
    fn create(&mut self, data: ScriptRecord<'a>) -> Script<'a> {
        self.scripts.push(data.unbind());
        self.alloc_counter += core::mem::size_of::<ScriptRecord<'static>>();
        Script(BaseIndex::last(&self.scripts))
    }
}

/// ### [16.1.4 Script Records](https://tc39.es/ecma262/#sec-script-records)
///
/// A Script Record encapsulates information about a script being evaluated.
#[derive(Debug, Bindable)]
pub(crate) struct ScriptRecord<'a> {
    /// ### \[\[Realm]]
    ///
    /// The realm within which this script was created. undefined if not yet
    /// assigned.
    realm: Realm<'a>,

    /// ### \[\[ECMAScriptCode]]
    ///
    /// The script compiled when it was parsed; taken when it is evaluated.
    pub(crate) executable: Option<Executable<'a>>,
    /// What GlobalDeclarationInstantiation needs from the script's code.
    pub(crate) declarations: GlobalDeclarations,
    pub(crate) is_strict: bool,

    /// ### \[\[LoadedModules]]
    ///
    /// A map from the specifier strings imported by this script to the
    /// resolved Module Record. The list does not contain two different Records
    /// with the same \[\[Specifier]].
    loaded_modules: LoadedModules<'a>,

    /// ### \[\[HostDefined]]
    ///
    /// Field reserved for use by host environments that need to associate
    /// additional information with a script.
    pub(crate) host_defined: Option<HostDefined>,

    /// Source text of the script
    ///
    /// The source text is kept in the heap strings vector, through the
    /// SourceCode struct.
    pub(crate) source_code: SourceCode<'a>,
}

impl HeapMarkAndSweep for ScriptRecord<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        let Self {
            realm,
            executable,
            declarations,
            is_strict: _,
            loaded_modules,
            host_defined: _,
            source_code,
        } = self;
        realm.mark_values(queues);
        executable.mark_values(queues);
        declarations.mark_values(queues);
        loaded_modules.mark_values(queues);
        source_code.mark_values(queues);
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        let Self {
            realm,
            executable,
            declarations,
            is_strict: _,
            loaded_modules,
            host_defined: _,
            source_code,
        } = self;
        realm.sweep_values(compactions);
        executable.sweep_values(compactions);
        declarations.sweep_values(compactions);
        loaded_modules.sweep_values(compactions);
        source_code.sweep_values(compactions);
    }
}

/// What GlobalDeclarationInstantiation needs from a script's code, collected
/// when the script is parsed.
#[derive(Debug, Default)]
pub(crate) struct GlobalDeclarations {
    /// LexicallyDeclaredNames.
    lex_names: Box<[Box<str>]>,
    /// VarDeclaredNames.
    var_names: Box<[Box<str>]>,
    /// The function declarations of VarScopedDeclarations in reverse order,
    /// only the last declaration of each name: functionsToInitialize.
    functions: Box<[(Box<str>, FunctionTemplate<'static>)]>,
    /// The BoundNames of the variable declarations of VarScopedDeclarations,
    /// in order.
    var_declaration_names: Box<[Box<str>]>,
    /// The BoundNames of LexicallyScopedDeclarations in order, and whether
    /// the declaration IsConstantDeclaration; None is "*default*".
    lex_declarations: Box<[(Option<Box<str>>, bool)]>,
}

impl GlobalDeclarations {
    /// Collects the declarations of a script body and compiles its function
    /// declarations, which GlobalDeclarationInstantiation instantiates in
    /// the script's (strict when `is_strict`) execution context.
    pub(crate) fn new<'s>(
        agent: &mut Agent,
        body: &'s [ast::Statement<'s>],
        source_code: SourceCode,
        scoping: &'s Scoping,
        nodes: &'s AstNodes<'s>,
        is_strict: bool,
        gc: NoGcScope,
    ) -> Self {
        let lex_names = script_lexically_declared_names(body)
            .into_iter()
            .map(|name| Box::from(name.as_str()))
            .collect();
        let var_names = script_var_declared_names(body)
            .into_iter()
            .map(|name| Box::from(name.as_str()))
            .collect();
        let var_declarations = script_var_scoped_declarations(body);
        let mut functions = vec![];
        let mut declared_function_names = AHashSet::default();
        for d in var_declarations.iter().rev() {
            if let VarScopedDeclaration::Function(d) = *d {
                let mut function_name = None;
                d.bound_names(&mut |identifier| {
                    assert!(function_name.is_none());
                    function_name = Some(identifier.name);
                });
                let function_name = function_name.unwrap();
                if declared_function_names.insert(function_name) {
                    let ast = FunctionAstRef::from(d);
                    let executable = Executable::compile_function_body(
                        agent,
                        CompileFunctionBodyData {
                            ast,
                            source_code,
                            scoping,
                            nodes,
                            is_strict: is_strict
                                || ast.ecmascript_code().has_use_strict_directive(),
                            is_lexical: false,
                        },
                        gc,
                    );
                    functions.push((
                        Box::from(function_name.as_str()),
                        FunctionTemplate::from_ast(ast, Some(executable)).unbind(),
                    ));
                }
            }
        }
        let mut var_declaration_names = vec![];
        for d in &var_declarations {
            if let VarScopedDeclaration::Variable(d) = d {
                d.id.bound_names(&mut |identifier| {
                    var_declaration_names.push(Box::from(identifier.name.as_str()));
                });
            }
        }
        let mut lex_declarations = vec![];
        for d in script_lexically_scoped_declarations(body) {
            let mut push = |identifier: &ast::BindingIdentifier, is_const: bool| {
                lex_declarations.push((Some(Box::from(identifier.name.as_str())), is_const));
            };
            match d {
                LexicallyScopedDeclaration::Variable(decl) => {
                    let is_const = decl.kind == ast::VariableDeclarationKind::Const;
                    decl.id
                        .bound_names(&mut |identifier| push(identifier, is_const));
                }
                LexicallyScopedDeclaration::Function(decl) => {
                    decl.bound_names(&mut |identifier| push(identifier, false))
                }
                LexicallyScopedDeclaration::Class(decl) => {
                    decl.bound_names(&mut |identifier| push(identifier, false))
                }
                #[cfg(feature = "typescript")]
                LexicallyScopedDeclaration::TSEnum(decl) => decl
                    .id
                    .bound_names(&mut |identifier| push(identifier, false)),
                LexicallyScopedDeclaration::DefaultExport => lex_declarations.push((None, false)),
            }
        }
        Self {
            lex_names,
            var_names,
            functions: functions.into_boxed_slice(),
            var_declaration_names: var_declaration_names.into_boxed_slice(),
            lex_declarations: lex_declarations.into_boxed_slice(),
        }
    }
}

impl HeapMarkAndSweep for GlobalDeclarations {
    fn mark_values(&self, queues: &mut WorkQueues) {
        for (_, template) in self.functions.iter() {
            template.mark_values(queues);
        }
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        for (_, template) in self.functions.iter_mut() {
            template.sweep_values(compactions);
        }
    }
}

/// ### [16.1.5 ParseScript ( sourceText, realm, hostDefined )](https://tc39.es/ecma262/#sec-parse-script)
///
/// The abstract operation ParseScript takes arguments _sourceText_ ([ECMAScript
/// source text]), _realm_ (a [Realm Record]), and _hostDefined_ ([anything])
/// and returns a Script Record or a non-empty List of SyntaxError objects. It
/// creates a Script Record based upon the result of parsing _sourceText_ as a
/// Script. The `strict` boolean is an additional parameter that can be used to
/// parse the _sourceText_ in strict mode: it is recommended to use strict mode
/// unless non-strict mode is required.
///
/// The resulting [`Script`] can be executed using the [`script_evaluation`]
/// function.
///
/// [`Script`]: crate::ecmascript::Script
/// [`script_evaluation`]: crate::ecmascript::script_evaluation
/// [ECMAScript source text]: crate::ecmascript::String
/// [Realm Record]: crate::ecmascript::Realm
/// [anything]: crate::ecmascript::HostDefined
pub fn parse_script<'a>(
    agent: &mut Agent,
    source_text: String,
    realm: Realm,
    strict: bool,
    host_defined: Option<HostDefined>,
    gc: NoGcScope<'a, '_>,
) -> Result<Script<'a>, Vec<OxcDiagnostic>> {
    // 1. Let script be ParseText(sourceText, Script).
    let source_type = SourceCodeType::Script { strict };

    let parse_result = SourceCode::parse_source(
        agent,
        source_text,
        source_type,
        #[cfg(feature = "typescript")]
        true,
        gc,
        |agent, parsed| {
            let ParseResult {
                source_code,
                body,
                directives,
                scoping,
                nodes,
                is_strict,
            } = parsed;
            let declarations =
                GlobalDeclarations::new(agent, body, source_code, scoping, nodes, is_strict, gc);
            let executable = Executable::compile_script(
                agent,
                body,
                directives,
                source_code,
                scoping,
                nodes,
                is_strict,
                gc,
            );
            (source_code, declarations, executable, is_strict)
        },
    );

    let (source_code, declarations, executable, is_strict) = match parse_result {
        // 2. If script is a List of errors, return script.
        Ok(result) => result,
        Err(errors) => {
            return Err(errors);
        }
    };

    // 3. Return Script Record {
    let script_record = ScriptRecord {
        // [[Realm]]: realm,
        realm: realm.unbind(),
        // [[ECMAScriptCode]]: script,
        executable: Some(executable.unbind()),
        declarations,
        is_strict,
        // [[LoadedModules]]: « »,
        loaded_modules: Default::default(),
        // [[HostDefined]]: hostDefined,
        host_defined,
        source_code: source_code.unbind(),
    };
    // }
    Ok(agent.heap.create(script_record).bind(gc))
}

/// ### [16.1.6 ScriptEvaluation ( scriptRecord )](https://tc39.es/ecma262/#sec-runtime-semantics-scriptevaluation)
///
/// The abstract operation ScriptEvaluation takes argument scriptRecord (a
/// Script Record) and returns either a normal completion containing an
/// ECMAScript language value or an abrupt completion.
pub fn script_evaluation<'a>(
    agent: &mut Agent,
    script: Script,
    mut gc: GcScope<'a, '_>,
) -> JsResult<'a, Value<'a>> {
    let script = script.bind(gc.nogc());
    let mut id = 0;
    ndt::script_evaluation_start!(|| {
        id = create_id(agent, script, gc.nogc());
        id
    });
    let script_record = script.get(agent);
    let realm_id = script_record.realm;
    let is_strict_mode = script_record.is_strict;
    let source_code = script_record.source_code;
    let realm = agent.get_realm_record_by_id(realm_id);

    // 1. Let globalEnv be scriptRecord.[[Realm]].[[GlobalEnv]].
    let global_env = realm.global_env.unwrap().bind(gc.nogc());

    // 2. Let scriptContext be a new ECMAScript code execution context.
    let script_context = ExecutionContext {
        // 3. Set the Function of scriptContext to null.
        function: None,

        // 4. Set the Realm of scriptContext to scriptRecord.[[Realm]].
        realm: realm_id.unbind(),

        // 5. Set the ScriptOrModule of scriptContext to scriptRecord.
        script_or_module: Some(ScriptOrModule::Script(script.unbind())),

        ecmascript_code: Some(ECMAScriptCode {
            // 6. Set the VariableEnvironment of scriptContext to globalEnv.
            variable_environment: Environment::Global(global_env.unbind()),

            // 7. Set the LexicalEnvironment of scriptContext to globalEnv.
            lexical_environment: Environment::Global(global_env.unbind()),

            // 8. Set the PrivateEnvironment of scriptContext to null.
            private_environment: None,

            is_strict_mode,

            this_value: None,

            source_code: source_code.unbind(),
        }),
    };

    // TODO: 9. Suspend the running execution context.

    // 10. Push scriptContext onto the execution context stack; scriptContext is now the running execution context.
    agent.push_execution_context(script_context);

    // 11. Let script be scriptRecord.[[ECMAScriptCode]].
    // NOTE: We cannot define the script here due to reference safety.

    // 12. Let result be Completion(GlobalDeclarationInstantiation(script, globalEnv)).
    let result = global_declaration_instantiation(
        agent,
        script.unbind(),
        global_env.unbind(),
        gc.reborrow(),
    )
    .unbind()
    .bind(gc.nogc());

    let Some(ScriptOrModule::Script(script)) = agent.running_execution_context().script_or_module
    else {
        panic!("Expected Script");
    };
    let script = script.bind(gc.nogc());

    // 13. If result.[[Type]] is normal, then
    let result: JsResult<Value> = match result {
        Ok(_) => {
            let bytecode = script
                .get_mut(agent)
                .executable
                .take()
                .expect("a Script is evaluated once")
                .bind(gc.nogc())
                .scope(agent, gc.nogc());
            // a. Set result to Completion(Evaluation of script).
            // b. If result.[[Type]] is normal and result.[[Value]] is empty, then
            // i. Set result to NormalCompletion(undefined).
            let result = Vm::execute(agent, bytecode.clone(), None, gc.reborrow())
                .into_js_result()
                .unbind()
                .bind(gc.into_nogc());
            bytecode.take(agent).try_drop(agent);
            result
        }
        Err(err) => Err(err.unbind().bind(gc.into_nogc())),
    };

    // 14. Suspend scriptContext and remove it from the execution context stack.
    _ = agent.pop_execution_context();

    // TODO: 15. Assert: The execution context stack is not empty.
    // This is not currently true as we do not push an "empty" context stack to the root before running script evaluation.
    // debug_assert!(!agent.execution_context_stack.is_empty());

    // 16. Resume the context that is now on the top of the execution context stack as the
    //     running execution context.
    // NOTE: This is done automatically.

    ndt::script_evaluation_done!(|| id);

    // 17. Return ? result.
    result
}

#[inline(never)]
fn create_id(agent: &Agent, script: Script, _: NoGcScope) -> u64 {
    u64::from(script.get(agent).source_code.get_index_u32())
}

/// ### [16.1.7 GlobalDeclarationInstantiation ( script, env )](https://tc39.es/ecma262/#sec-globaldeclarationinstantiation)
///
/// The abstract operation GlobalDeclarationInstantiation takes arguments
/// script (a Script Parse Node) and env (a Global Environment Record) and
/// returns either a normal completion containing UNUSED or a throw completion.
/// script is the Script for which the execution context is being established.
/// env is the global environment in which bindings are to be created.
///
fn global_declaration_instantiation<'a>(
    agent: &mut Agent,
    script: Script,
    env: GlobalEnvironment,
    mut gc: GcScope<'a, '_>,
) -> JsResult<'a, ()> {
    let script = script.bind(gc.nogc());
    let env = env.bind(gc.nogc());
    let scoped_env = env.scope(agent, gc.nogc());
    // 11. Let script be scriptRecord.[[ECMAScriptCode]].
    let declarations = &script.get(agent).declarations;
    // 1. Let lexNames be the LexicallyDeclaredNames of script.
    let lex_names = declarations.lex_names.clone();
    // 2. Let varNames be the VarDeclaredNames of script.
    let var_names = declarations.var_names.clone();
    // 5. Let varDeclarations be the VarScopedDeclarations of script.
    let function_names: Vec<Box<str>> = declarations
        .functions
        .iter()
        .map(|(name, _)| name.clone())
        .collect();
    let var_declaration_names = declarations.var_declaration_names.clone();
    // 13. Let lexDeclarations be the LexicallyScopedDeclarations of script.
    let lex_declarations = declarations.lex_declarations.clone();
    let script = script.scope(agent, gc.nogc());

    // 3. For each element name of lexNames, do
    for name in lex_names.iter() {
        let env = scoped_env.get(agent).bind(gc.nogc());
        let name_atom = name;
        let name = String::from_str(agent, name, gc.nogc());
        if
        // a. If env.HasVarDeclaration(name) is true, throw a SyntaxError exception.
        env.has_var_declaration(agent, name)
            // b. If env.HasLexicalDeclaration(name) is true, throw a SyntaxError exception.
            || env.has_lexical_declaration(agent, name)
            // c. Let hasRestrictedGlobal be ? env.HasRestrictedGlobalProperty(name).
            // d. If hasRestrictedGlobal is true, throw a SyntaxError exception.
            || env.unbind().has_restricted_global_property(agent, name.unbind(), gc.reborrow()).unbind()?.bind(gc.nogc())
        {
            let error_message = format!(
                "Redeclaration of restricted global property '{}'.",
                name_atom
            );
            return Err(agent.throw_exception(
                ExceptionType::SyntaxError,
                error_message,
                gc.into_nogc(),
            ));
        }
    }

    let env = scoped_env.get(agent).bind(gc.nogc());
    // 4. For each element name of varNames, do
    for name in var_names.iter() {
        // a. If env.HasLexicalDeclaration(name) is true, throw a SyntaxError exception.
        let name = String::from_str(agent, name, gc.nogc());
        if env.has_lexical_declaration(agent, name) {
            let error_message = format!(
                "Redeclaration of lexical binding '{}'.",
                name.to_string_lossy_(agent)
            );
            return Err(agent.throw_exception(
                ExceptionType::SyntaxError,
                error_message,
                gc.into_nogc(),
            ));
        }
    }

    // 6. Let functionsToInitialize be a new empty List.
    let mut functions_to_initialize = vec![];
    // 7. Let declaredFunctionNames be a new empty List.
    let mut declared_function_names = AHashSet::default();
    // 8. For each element d of varDeclarations, in reverse List order, do
    // a. If d is not either a VariableDeclaration, a ForBinding, or a BindingIdentifier, then
    // i. Assert: d is either a FunctionDeclaration, a GeneratorDeclaration, an AsyncFunctionDeclaration, or an AsyncGeneratorDeclaration.
    // ii. NOTE: If there are multiple function declarations for the same name, the last declaration is used.
    // iii. Let fn be the sole element of the BoundNames of d.
    // iv. If declaredFunctionNames does not contain fn, then
    // Note: the declarations were collected in this order, the last one of
    // each name, when the script was parsed.
    for (index, function_name) in function_names.iter().enumerate() {
        declared_function_names.insert(function_name.as_ref());
        // 1. Let fnDefinable be ? env.CanDeclareGlobalFunction(fn).
        let fn_name = String::from_str(agent, function_name, gc.nogc());
        let fn_definable = scoped_env
            .get(agent)
            .can_declare_global_function(agent, fn_name.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        // 2. If fnDefinable is false, throw a TypeError exception.
        if !fn_definable {
            let error_message = format!("Cannot declare of global function '{}'.", function_name);
            return Err(agent.throw_exception(
                ExceptionType::TypeError,
                error_message,
                gc.into_nogc(),
            ));
        }
        // 3. Append fn to declaredFunctionNames.
        // 4. Insert d as the first element of functionsToInitialize.
        functions_to_initialize.push(index);
    }

    // 9. Let declaredVarNames be a new empty List.
    let mut declared_var_names = AHashSet::default();
    // 10. For each element d of varDeclarations, do
    // a. If d is either a VariableDeclaration, a ForBinding, or a BindingIdentifier, then
    // i. For each String vn of the BoundNames of d, do
    for vn in var_declaration_names.iter() {
        // 1. If declaredFunctionNames does not contain vn, then
        if !declared_function_names.contains(vn.as_ref()) {
            // a. Let vnDefinable be ? env.CanDeclareGlobalVar(vn).
            // TODO: This is a very problematic area for lifetimes.
            // CanDeclareGlobalVar can trigger GC, but we also need to
            // hash the strings to eliminate duplicates...
            let vn = String::from_str(agent, vn, gc.nogc()).unbind();
            let vn_definable = scoped_env
                .get(agent)
                .can_declare_global_var(agent, vn, gc.reborrow())
                .unbind()?
                .bind(gc.nogc());
            // b. If vnDefinable is false, throw a TypeError exception.
            if !vn_definable {
                let error_message = format!(
                    "Cannot declare global variable '{}'.",
                    vn.to_string_lossy_(agent)
                );
                return Err(agent.throw_exception(
                    ExceptionType::TypeError,
                    error_message,
                    gc.into_nogc(),
                ));
            }
            // c. If declaredVarNames does not contain vn, then
            // i. Append vn to declaredVarNames.
            declared_var_names.insert(vn);
        }
    }

    // 11. NOTE: No abnormal terminations occur after this algorithm step if the
    //     global object is an ordinary object. However, if the global object is
    //     a Proxy exotic object it may exhibit behaviours that cause abnormal
    //     terminations in some of the following steps.
    // 12. NOTE: Annex B.3.2.2 adds additional steps at this point.

    // 14. Let privateEnv be null.
    let private_env = None;
    let env = scoped_env.get(agent).bind(gc.nogc());
    // 15. For each element d of lexDeclarations, do
    // a. NOTE: Lexically declared names are only instantiated here but not initialized.
    // b. For each element dn of the BoundNames of d, do
    for (dn, is_const) in lex_declarations.iter() {
        let dn = match dn {
            Some(dn) => String::from_str(agent, dn, gc.nogc()),
            None => BUILTIN_STRING_MEMORY._default_,
        };
        if *is_const {
            // i. If IsConstantDeclaration of d is true, then
            // 1. Perform ? env.CreateImmutableBinding(dn, true).
            env.create_immutable_binding(agent, dn, true, gc.nogc())
                .unbind()?
                .bind(gc.nogc());
        } else {
            // ii. Else,
            // 1. Perform ? env.CreateMutableBinding(dn, false).
            env.create_mutable_binding(agent, dn, false, gc.nogc())
                .unbind()?
                .bind(gc.nogc());
        }
    }

    // 16. For each Parse Node f of functionsToInitialize, do
    for index in functions_to_initialize {
        // a. Let fn be the sole element of the BoundNames of f.
        let (function_name, template) = {
            let (function_name, template) =
                &script.get(agent).get(agent).declarations.functions[index];
            (function_name.clone(), template.bind(gc.nogc()))
        };
        let function_name = String::from_str(agent, &function_name, gc.nogc());
        let env = scoped_env.get(agent).bind(gc.nogc());
        // b. Let fo be InstantiateFunctionObject of f with arguments env and privateEnv.
        let fo = instantiate_ordinary_function_object_from_template(
            agent,
            function_name.into(),
            template,
            Environment::Global(env),
            private_env,
            gc.nogc(),
        );
        // c. Perform ? env.CreateGlobalFunctionBinding(fn, fo, false).
        env.unbind()
            .create_global_function_binding(
                agent,
                function_name.unbind(),
                fo.unbind().into(),
                false,
                gc.reborrow(),
            )
            .unbind()?
            .bind(gc.nogc());
    }

    // 17. For each String vn of declaredVarNames, do
    for vn in declared_var_names {
        // a. Perform ? env.CreateGlobalVarBinding(vn, false).
        let cache = PropertyLookupCache::new(agent, vn.to_property_key());
        scoped_env
            .get(agent)
            .create_global_var_binding(agent, vn, cache, false, gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
    }
    // 18. Return UNUSED.
    Ok(())
}

#[cfg(test)]
mod test {
    use std::ops::ControlFlow;

    use crate::{
        ecmascript::{
            Agent, AgentOptions, ArgumentsList, Array, BUILTIN_STRING_MEMORY, Behaviour,
            BuiltinFunctionArgs, DefaultHostHooks, ExceptionType, InternalMethods, JsResult,
            Number, Object, PropertyKey, SmallInteger, String, TryHasBindingContinue, TryHasResult,
            Value, create_builtin_function, create_data_property_or_throw,
            initialize_default_realm, parse_script, script_evaluation, unwrap_try,
        },
        engine::{Bindable, GcScope, Scopable},
        heap::ArenaAccess,
    };

    #[test]
    fn empty_script() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        assert_eq!(result, Value::Undefined);
    }

    #[test]
    fn basic_constants() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "true", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        assert_eq!(result, true.into());
    }

    #[test]
    fn unary_minus() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "-2", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        assert_eq!(result, (-2).into());
    }

    #[test]
    fn unary_void() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "void (2 + 2 + 6)", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        assert_eq!(result, Value::Undefined);
    }

    #[test]
    fn unary_plus() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "+(54)", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        assert_eq!(result, (54).into());
    }

    #[test]
    fn logical_not() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "!true", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        assert_eq!(result, (false).into());
    }

    #[test]
    fn bitwise_not() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "~0b1111", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        assert_eq!(result, (-16).into());
    }

    #[test]
    fn unary_typeof() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(&mut agent, "typeof undefined", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "undefined", gc.nogc())
        );

        let source_text = String::from_static_str(&mut agent, "typeof null", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "object", gc.nogc())
        );

        let source_text = String::from_static_str(&mut agent, "typeof \"string\"", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "string", gc.nogc())
        );

        let source_text = String::from_static_str(&mut agent, "typeof Symbol()", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "symbol", gc.nogc())
        );

        let source_text = String::from_static_str(&mut agent, "typeof true", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "boolean", gc.nogc())
        );

        let source_text = String::from_static_str(&mut agent, "typeof 3", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "number", gc.nogc())
        );

        let source_text = String::from_static_str(&mut agent, "typeof 3n", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "bigint", gc.nogc())
        );

        let source_text = String::from_static_str(&mut agent, "typeof {}", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "object", gc.nogc())
        );

        let source_text = String::from_static_str(&mut agent, "typeof (function() {})", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "function", gc.nogc())
        );
    }

    #[test]
    fn binary_add() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "2 + 2 + 6", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        assert_eq!(result, (10).into());
    }

    #[test]
    fn var_assign() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "var foo = 3;", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Undefined);
    }

    #[test]
    fn empty_object() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "var foo = {};", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_undefined());
        let key = PropertyKey::from_static_str(&mut agent, "foo", gc.nogc());
        let foo = unwrap_try(agent.current_global_object(gc.nogc()).try_get_own_property(
            &mut agent,
            key,
            None,
            gc.nogc(),
        ))
        .unwrap()
        .value
        .unwrap();
        assert!(foo.is_object());
        let result = Object::try_from(foo).unwrap();
        assert!(
            result
                .unbind()
                .internal_own_property_keys(&mut agent, gc)
                .unwrap()
                .is_empty()
        );
    }

    #[test]
    fn non_empty_object() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "var foo = { a: 3 };", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_undefined());
        let key = PropertyKey::from_static_str(&mut agent, "foo", gc.nogc());
        let foo = unwrap_try(agent.current_global_object(gc.nogc()).try_get_own_property(
            &mut agent,
            key,
            None,
            gc.nogc(),
        ))
        .unwrap()
        .value
        .unwrap();
        assert!(foo.is_object());
        let result = Object::try_from(foo).unwrap();
        let key = PropertyKey::from_static_str(&mut agent, "a", gc.nogc());
        assert_eq!(
            result.try_has_property(&mut agent, key, None, gc.nogc()),
            ControlFlow::Continue(TryHasResult::Offset(0, result))
        );
        assert_eq!(
            unwrap_try(result.try_get_own_property(&mut agent, key, None, gc.nogc()))
                .unwrap()
                .value,
            Some(Value::from(3))
        );
    }

    #[test]
    fn empty_array() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "var foo = [];", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_undefined());
        let foo_key = String::from_static_str(&mut agent, "foo", gc.nogc());
        let foo = unwrap_try(agent.current_global_env(gc.nogc()).try_get_binding_value(
            &mut agent,
            foo_key,
            None,
            true,
            gc.nogc(),
        ));
        assert!(foo.is_object());
        let result = Object::try_from(foo).unwrap();
        let keys = unwrap_try(result.try_own_property_keys(&mut agent, gc.nogc()));
        assert_eq!(keys.len(), 1);
        assert_eq!(keys[0], BUILTIN_STRING_MEMORY.length.to_property_key());
    }

    #[test]
    fn non_empty_array() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "var foo = [ 'a', 3 ];", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_undefined());
        let foo_key = String::from_static_str(&mut agent, "foo", gc.nogc());
        let foo = unwrap_try(agent.current_global_env(gc.nogc()).try_get_binding_value(
            &mut agent,
            foo_key,
            None,
            true,
            gc.nogc(),
        ));
        assert!(foo.is_object());
        let result = Array::try_from(foo).unwrap();
        let key = PropertyKey::Integer(0.into());
        assert_eq!(
            result.try_has_property(&mut agent, key, None, gc.nogc()),
            ControlFlow::Continue(TryHasResult::Custom(0, result.into()))
        );
        assert_eq!(
            unwrap_try(result.try_get_own_property(&mut agent, key, None, gc.nogc()))
                .unwrap()
                .value,
            Some(Value::from_static_str(&mut agent, "a", gc.nogc()))
        );
        let key = PropertyKey::Integer(1.into());
        assert_eq!(
            result.try_has_property(&mut agent, key, None, gc.nogc()),
            ControlFlow::Continue(TryHasResult::Custom(1, result.into()))
        );
        assert_eq!(
            unwrap_try(result.try_get_own_property(&mut agent, key, None, gc.nogc()))
                .unwrap()
                .value,
            Some(Value::from(3))
        );
    }

    #[test]
    fn empty_function() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "function foo() {}", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_undefined());
        let source_text =
            String::from_static_str(&mut agent, "let i = 0; const a = 'foo'; i = 3;", gc.nogc());
        agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        let global_env = agent.current_global_env(gc.nogc());
        let foo_key = String::from_static_str(&mut agent, "foo", gc.nogc());
        assert!(matches!(
            global_env.try_has_binding(&mut agent, foo_key, None, gc.nogc()),
            ControlFlow::Continue(TryHasBindingContinue::Result(true))
        ));
        assert!(
            unwrap_try(global_env.try_get_binding_value(
                &mut agent,
                foo_key,
                None,
                true,
                gc.nogc()
            ))
            .is_function(),
        );
    }

    #[test]
    fn empty_iife_function_call() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "(function() {})()", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_undefined());
    }

    #[test]
    fn empty_named_function_call() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text =
            String::from_static_str(&mut agent, "var f = function() {}; f();", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_undefined());
    }

    #[test]
    fn empty_declared_function_call() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "function f() {}; f();", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_undefined());
    }

    #[test]
    fn non_empty_iife_function_call() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text =
            String::from_static_str(&mut agent, "(function() { return 3 })()", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Number::from(3).into());
    }

    #[test]
    fn builtin_function_call() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let global = agent.current_global_object(gc.nogc());

        fn test_builtin_function<'a>(
            _: &mut Agent,
            _: Value,
            arguments: ArgumentsList,
            _: GcScope<'a, '_>,
        ) -> JsResult<'a, Value<'a>> {
            let arg_0 = arguments.get(0);
            if Value::Boolean(true) == arg_0 {
                Ok(Value::from(3))
            } else {
                Ok(Value::Null)
            }
        }

        let func = create_builtin_function(
            &mut agent,
            Behaviour::Regular(test_builtin_function),
            BuiltinFunctionArgs::new(1, "test"),
            gc.nogc(),
        );

        let key = PropertyKey::from_static_str(&mut agent, "test", gc.nogc());
        create_data_property_or_throw(
            &mut agent,
            global.unbind(),
            key.unbind(),
            func.unbind().into(),
            gc.reborrow(),
        )
        .unwrap();

        let source_text = String::from_static_str(&mut agent, "test(true)", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::from(3));

        let source_text = String::from_static_str(&mut agent, "test()", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Null);

        let source_text = String::from_static_str(&mut agent, "test({})", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Null);
    }

    #[test]
    fn if_statement() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(&mut agent, "if (true) 3", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Number::from(3).into());

        let source_text = String::from_static_str(&mut agent, "if (false) 3", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Undefined);
    }

    #[test]
    fn if_else_statement() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(
            &mut agent,
            "var foo = function() { if (true) { return 3; } else { return 5; } }; foo()",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Number::from(3).into());

        let source_text = String::from_static_str(
            &mut agent,
            "var bar = function() { if (false) { return 3; } else { return 5; } }; bar()",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Number::from(5).into());
    }

    #[test]
    fn static_property_access() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text =
            String::from_static_str(&mut agent, "var foo = { a: 3 }; foo.a", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Number::from(3).into());
    }

    #[test]
    fn deep_static_property_access() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(
            &mut agent,
            "var fn = function() { return 3; }; var foo = { a: { b: fn } }; foo.a.b()",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Number::from(3).into());
    }

    #[test]
    fn computed_property_access() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(
            &mut agent,
            "var foo = { a: 3 }; var prop = 'a'; foo[prop]",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Number::from(3).into());
    }
    #[test]
    fn for_loop() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text =
            String::from_static_str(&mut agent, "var i = 0; for (; i < 3; i++) {}", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Undefined);
        let key = PropertyKey::from_static_str(&mut agent, "i", gc.nogc());
        let i: Value = unwrap_try(agent.current_global_object(gc.nogc()).try_get_own_property(
            &mut agent,
            key,
            None,
            gc.nogc(),
        ))
        .unwrap()
        .value
        .unwrap();
        assert_eq!(i, Value::from(3));
    }

    #[test]
    fn lexical_declarations() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text =
            String::from_static_str(&mut agent, "let i = 0; const a = 'foo'; i = 3;", gc.nogc());
        agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        let realm = agent.current_realm(gc.nogc());
        let global_env = agent
            .get_realm_record_by_id(realm)
            .global_env
            .unwrap()
            .bind(gc.nogc());
        let a_key = String::from_static_str(&mut agent, "a", gc.nogc());
        let i_key = String::from_static_str(&mut agent, "i", gc.nogc());
        assert!(matches!(
            global_env.try_has_binding(&mut agent, a_key, None, gc.nogc()),
            ControlFlow::Continue(TryHasBindingContinue::Result(true))
        ));
        assert!(matches!(
            global_env.try_has_binding(&mut agent, i_key, None, gc.nogc()),
            ControlFlow::Continue(TryHasBindingContinue::Result(true))
        ));
        assert_eq!(
            unwrap_try(global_env.try_get_binding_value(&mut agent, a_key, None, true, gc.nogc())),
            String::from_small_string("foo").into()
        );
        assert_eq!(
            unwrap_try(global_env.try_get_binding_value(&mut agent, i_key, None, true, gc.nogc())),
            Value::from(3)
        );
    }

    #[test]
    fn lexical_declarations_in_block() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(
            &mut agent,
            "{ let i = 0; const a = 'foo'; i = 3; }",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, 3.into());

        let realm = agent.current_realm(gc.nogc());
        let a_key = String::from_static_str(&mut agent, "a", gc.nogc());
        let i_key = String::from_static_str(&mut agent, "i", gc.nogc());
        let global_env = agent
            .get_realm_record_by_id(realm)
            .global_env
            .unwrap()
            .bind(gc.nogc());
        assert!(!global_env.has_lexical_declaration(&agent, a_key));
        assert!(!global_env.has_lexical_declaration(&agent, i_key));
    }

    #[test]
    fn object_property_assignment() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text =
            String::from_static_str(&mut agent, "var foo = {}; foo.a = 42; foo", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        let object = Object::try_from(result).unwrap().unbind().bind(gc.nogc());

        let pk = PropertyKey::from_static_str(&mut agent, "a", gc.nogc());
        assert_eq!(
            object
                .unbind()
                .internal_get(&mut agent, pk.unbind(), object.unbind().into(), gc)
                .unwrap(),
            Value::Integer(SmallInteger::from(42))
        );
    }

    #[test]
    fn try_catch_not_thrown() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text = String::from_static_str(
            &mut agent,
            "let a = 0; try { a++; } catch { a = 500; }; a++; a",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(2)));
    }

    #[test]
    fn try_catch_thrown() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(
            &mut agent,
            "let a = 0; try { throw null; a = 500 } catch { a++; }; a++; a",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(2)));
    }

    #[test]
    fn catch_binding() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(
            &mut agent,
            "let err; try { throw 'thrown'; } catch(e) { err = e; }; err",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "thrown", gc.nogc())
        );
    }

    #[test]
    fn throwing_in_try_restores_lexical_environment() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(
            &mut agent,
            "let a = 42; try { let a = 62; throw 'thrown'; } catch { }; a",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(42)));
    }

    #[test]
    fn function_argument_bindings() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(
            &mut agent,
            "const foo = function (a) { return a + 10; }; foo(32)",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(42)));
    }

    #[test]
    fn logical_and() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(&mut agent, "true && true", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Boolean(true));

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "true && false && true", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Boolean(false));
    }

    #[test]
    fn logical_or() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(&mut agent, "false || false", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Boolean(false));

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "true || false || true", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Boolean(true));
    }

    #[test]
    fn nullish_coalescing() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(&mut agent, "null ?? 42", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(42)));

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "'foo' ?? 12", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "foo", gc.nogc())
        );

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "undefined ?? null", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Null);
    }

    #[test]
    fn string_concat() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(&mut agent, "'foo' + '' + 'bar'", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "foobar", gc.nogc())
        );

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text =
            String::from_static_str(&mut agent, "'foo' + ' a heap string'", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "foo a heap string", gc.nogc())
        );

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(
            &mut agent,
            "'Concatenating ' + 'two heap strings'",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "Concatenating two heap strings", gc.nogc())
        );
    }

    #[test]
    fn property_access_on_functions() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text =
            String::from_static_str(&mut agent, "function foo() {}; foo.bar", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Undefined);

        let source_text = String::from_static_str(&mut agent, "foo.bar = 42; foo.bar", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(42)));

        let source_text = String::from_static_str(&mut agent, "foo.name", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "foo", gc.nogc())
        );

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "foo.length", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::zero()));

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "foo.prototype", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert!(result.is_object())
    }

    #[test]
    fn name_and_length_on_builtin_functions() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(&mut agent, "TypeError.name", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "TypeError", gc.nogc())
        );

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "TypeError.length", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(1)));
    }

    #[test]
    fn constructor() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text =
            String::from_static_str(&mut agent, "function foo() {}; foo.prototype", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        let foo_prototype = Object::try_from(result)
            .unwrap()
            .unbind()
            .scope(&mut agent, gc.nogc());

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "new foo()", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        let instance = Object::try_from(result).unwrap();
        assert_eq!(
            unwrap_try(
                instance
                    .unbind()
                    .try_get_prototype_of(&mut agent, gc.nogc())
            )
            .unwrap(),
            foo_prototype.get(&agent)
        );
    }

    #[test]
    fn this_expression() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(
            &mut agent,
            "function foo() { this.bar = 42; }; new foo().bar",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(42)));

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(
            &mut agent,
            "foo.prototype.baz = function() { return this.bar + 10; }; (new foo()).baz()",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Integer(SmallInteger::from(52)));
    }

    #[test]
    fn symbol_stringification() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(&mut agent, "+Symbol()", gc.nogc());
        let result = agent.run_script(source_text.unbind(), gc.reborrow());
        assert!(result.is_err());
        let result = result.unwrap_err().value();
        let Value::Error(result) = result else {
            unreachable!()
        };
        assert_eq!(result.get(&agent).kind, ExceptionType::TypeError);

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "+Symbol('foo')", gc.nogc());
        let result = agent.run_script(source_text.unbind(), gc.reborrow());
        assert!(result.is_err());
        let result = result.unwrap_err().value();
        let Value::Error(result) = result else {
            unreachable!()
        };
        assert_eq!(result.get(&agent).kind, ExceptionType::TypeError);

        let source_text = String::from_static_str(&mut agent, "String(Symbol())", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(
            result.unbind(),
            Value::from_static_str(&mut agent, "Symbol()", gc.nogc())
        );

        let realm = agent.current_realm(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "String(Symbol('foo'))", gc.nogc());
        let script = parse_script(&mut agent, source_text, realm, false, None, gc.nogc()).unwrap();
        let value = script_evaluation(&mut agent, script.unbind(), gc.reborrow()).unwrap();
        assert_eq!(
            value.unbind(),
            Value::from_static_str(&mut agent, "Symbol(foo)", gc.nogc())
        );
    }

    #[test]
    fn instanceof() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(&mut agent, "3 instanceof Number", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, false.into());

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "'foo' instanceof String", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, false.into());

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "({}) instanceof Object", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, true.into());

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "({}) instanceof Array", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, false.into());

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "([]) instanceof Object", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, true.into());

        // let realm = agent.current_realm_id(gc.nogc());
        let source_text = String::from_static_str(&mut agent, "([]) instanceof Array", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, true.into());
    }

    #[test]
    fn array_binding_pattern() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());

        let source_text =
            String::from_static_str(&mut agent, "const [a, b, , c] = [1, 2, 3, 4];", gc.nogc());
        agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        let a_key = String::from_static_str(&mut agent, "a", gc.nogc());
        let b_key = String::from_static_str(&mut agent, "b", gc.nogc());
        let c_key = String::from_static_str(&mut agent, "c", gc.nogc());

        let realm = agent.current_realm(gc.nogc());
        let global_env = agent
            .get_realm_record_by_id(realm)
            .global_env
            .unwrap()
            .bind(gc.nogc());
        assert!(global_env.has_lexical_declaration(&agent, a_key));
        assert!(global_env.has_lexical_declaration(&agent, b_key));
        assert!(global_env.has_lexical_declaration(&agent, c_key));
        assert_eq!(
            unwrap_try(global_env.try_get_binding_value(&mut agent, a_key, None, true, gc.nogc())),
            1.into()
        );
        assert_eq!(
            unwrap_try(global_env.try_get_binding_value(&mut agent, b_key, None, true, gc.nogc())),
            2.into()
        );
        assert_eq!(
            unwrap_try(global_env.try_get_binding_value(&mut agent, c_key, None, true, gc.nogc())),
            4.into()
        );
    }

    #[test]
    fn do_while() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text =
            String::from_static_str(&mut agent, "let i = 0; do { i++ } while(i < 10)", gc.nogc());
        agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();

        let realm = agent.current_realm(gc.nogc());
        let i_key = String::from_static_str(&mut agent, "i", gc.nogc());
        let global_env = agent
            .get_realm_record_by_id(realm)
            .global_env
            .unwrap()
            .bind(gc.nogc());
        assert!(global_env.has_lexical_declaration(&agent, i_key));

        assert_eq!(
            unwrap_try(global_env.try_get_binding_value(
                &mut agent,
                i_key.unbind(),
                None,
                true,
                gc.nogc()
            )),
            10.into()
        );
    }

    #[test]
    fn no_implicit_return() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text =
            String::from_static_str(&mut agent, "function foo() { 42; }; foo()", gc.nogc());
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap();
        assert_eq!(result, Value::Undefined);
    }

    #[test]
    fn for_in_loop() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        // let realm = agent.current_realm_id(gc.nogc());

        let source_text = String::from_static_str(
            &mut agent,
            "for (let i in { a: 1, b: 2, c: 3 }) { i; }",
            gc.nogc(),
        );
        let result = agent
            .run_script(source_text.unbind(), gc.reborrow())
            .unwrap()
            .unbind()
            .bind(gc.nogc());
        assert_eq!(result, Value::from_static_str(&mut agent, "c", gc.nogc()));
    }

    /// What a read of a global variable goes by where the variable was
    /// found ([`GlobalScopeSeen`](crate::ecmascript::GlobalScopeSeen)) is
    /// forgotten by whatever changes it without the read seeing so: a
    /// collection (which moves nothing here, so that no script tells), a
    /// property removed from the global object, a lexical declaration of a
    /// later script. And it is seen again by the next read.
    #[test]
    fn the_seen_state_of_the_global_scope_is_forgotten_by_what_changes_it() {
        let (mut gc, mut scope) = GcScope::create_root();
        let mut gc = GcScope::new(&mut gc, &mut scope);
        let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
        initialize_default_realm(&mut agent, gc.reborrow());
        fn run(agent: &mut Agent, text: &'static str, mut gc: GcScope) -> Value<'static> {
            let source_text = String::from_static_str(agent, text, gc.nogc());
            agent
                .run_script(source_text.unbind(), gc.reborrow())
                .unwrap()
                .unbind()
        }

        let found = run(
            &mut agent,
            "var seen = 1; function read() { return seen; } read(); read()",
            gc.reborrow(),
        );
        assert_eq!(found, 1.into());
        assert!(agent.global_scope_seen.remembers());

        agent.gc(gc.reborrow());
        assert!(!agent.global_scope_seen.remembers());
        assert_eq!(run(&mut agent, "read()", gc.reborrow()), 1.into());
        assert!(agent.global_scope_seen.remembers());

        let found = run(
            &mut agent,
            "globalThis.removable = 2; read(); delete globalThis.removable",
            gc.reborrow(),
        );
        assert_eq!(found, true.into());
        assert!(!agent.global_scope_seen.remembers());
        assert_eq!(run(&mut agent, "read()", gc.reborrow()), 1.into());
        assert!(agent.global_scope_seen.remembers());

        run(&mut agent, "let later = 3;", gc.reborrow());
        assert!(!agent.global_scope_seen.remembers());
        assert_eq!(run(&mut agent, "read() + later", gc.reborrow()), 4.into());
        assert!(agent.global_scope_seen.remembers());

        run(&mut agent, "const fixed = 5;", gc.reborrow());
        assert!(!agent.global_scope_seen.remembers());
        assert_eq!(run(&mut agent, "read() + fixed", gc.reborrow()), 6.into());
        assert!(agent.global_scope_seen.remembers());
    }

    /// What is kept of the shapes that were found (the shape of an object
    /// of a prototype, the shape arrived at from a shape by a key) is of
    /// the collection it was found in: after another, the handles name what
    /// took the places of the things they named. Here things die in front
    /// of the ones that were kept, so that those move and others come to
    /// where they were: prototypes of other makers, and shapes with other
    /// keys. How many must die for one to land exactly there is the
    /// heap's own business, so every number of them up to a dozen is
    /// tried, each in an agent of its own.
    #[test]
    fn the_shapes_that_are_kept_are_not_read_after_a_collection() {
        fn run(
            agent: &mut Agent,
            text: std::string::String,
            mut gc: GcScope,
        ) -> std::string::String {
            let text: &'static str = std::boxed::Box::leak(text.into_boxed_str());
            let source_text = String::from_static_str(agent, text, gc.nogc());
            let value = agent
                .run_script(source_text.unbind(), gc.reborrow())
                .unwrap()
                .unbind();
            let Ok(text) = String::try_from(value) else {
                panic!("the script ends with a String");
            };
            text.to_string_lossy_(agent).into_owned()
        }
        // The shape of an object of a prototype: objects die in front of
        // the prototypes of two makers, the first of which made the last
        // object before the collection.
        for garbage in 0..12 {
            let (mut gc, mut scope) = GcScope::create_root();
            let mut gc = GcScope::new(&mut gc, &mut scope);
            let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
            initialize_default_realm(&mut agent, gc.reborrow());
            let made = run(
                &mut agent,
                format!(
                    "function maker(id, first, second) {{ var M = new Function('v', 'this.' + first + ' = v; this.' + second + ' = v;'); M.prototype.id = id; return M; }}
                     function show(o) {{ return o.id + ':' + Object.keys(o).join(','); }}
                     var warm = maker('W', 'w', 'x'); show(new warm(0)); show(new warm(1));
                     var junk = []; for (var i = 0; i < {garbage}; i++) junk.push({{}});
                     var B = maker('B', 'c', 'd'), C = maker('C', 'e', 'f'), D = maker('D', 'g', 'h');
                     var made = show(new D(0)) + show(new D(1)) + show(new C(0)) + show(new C(1));
                     var last = new B(1); last = new B(2); made"
                ),
                gc.reborrow(),
            );
            assert_eq!(made, "D:g,hD:g,hC:e,fC:e,f");
            run(
                &mut agent,
                "junk = null; last = null; 'dropped'".into(),
                gc.reborrow(),
            );
            agent.gc(gc.reborrow());
            assert_eq!(
                run(
                    &mut agent,
                    "var c = new C(2), d = new D(2), b = new B(3); show(c) + ' ' + show(d) + ' ' + show(b)".into(),
                    gc.reborrow()
                ),
                "C:e,f D:g,h B:c,d",
                "with {garbage} objects dead in front"
            );
        }
        // The shape arrived at by a key: shapes that no cache holds die in
        // front of two chains of shapes with a shape of another kind
        // between the links of the second.
        for garbage in 0..12 {
            let (mut gc, mut scope) = GcScope::create_root();
            let mut gc = GcScope::new(&mut gc, &mut scope);
            let mut agent = Agent::new(AgentOptions::default(), &DefaultHostHooks);
            initialize_default_realm(&mut agent, gc.reborrow());
            let made = run(
                &mut agent,
                format!(
                    "var junk = []; for (var i = 0; i < {garbage}; i++) junk.push(JSON.parse('{{\"g' + i + '\":1}}'));
                     function s() {{ var o = {{}}; o.k1 = 1; o.zz = 2; return o; }}
                     function t() {{ var o = {{}}; o.k2 = 1; return o; }}
                     function u() {{ var o = {{}}; o.other = 1; return o; }}
                     function zz(o) {{ o.zz = 2; return o; }}
                     s(); s();
                     var w = t(); u(); zz(w); zz(t()); u();
                     s(); s(); Object.keys(zz(t())).join(',')"
                ),
                gc.reborrow(),
            );
            assert_eq!(made, "k2,zz");
            run(
                &mut agent,
                "junk = null; w = null; 'dropped'".into(),
                gc.reborrow(),
            );
            agent.gc(gc.reborrow());
            assert_eq!(
                run(
                    &mut agent,
                    "var a = zz(t()), b = s(), c = u(); Object.keys(a).join(',') + ' ' + Object.keys(b).join(',') + ' ' + Object.keys(c).join(',') + ' ' + a.k2 + a.zz + b.k1 + b.zz + c.other".into(),
                    gc.reborrow()
                ),
                "k2,zz k1,zz other 12121",
                "with {garbage} shapes dead in front"
            );
        }
    }

    /// An Agent that prints what it executes reads every instruction with
    /// care and prints it with its arguments before the loop of
    /// instructions runs it as it runs any other. The same script in such
    /// an Agent and in one that prints nothing gives the same, which is
    /// what Node gives for it: `typeof` compared with the name of a type,
    /// the operators of one operand and a numeric literal with a sign, a
    /// step of a local whose value is used, and the logical operators
    /// whose value is used, on values of every kind. Each of those is an
    /// instruction, or an argument of one, that is printed its own way.
    #[test]
    fn an_agent_that_prints_what_it_executes_gives_the_same() {
        fn run(print_internals: bool, text: &'static str) -> std::string::String {
            let (mut gc, mut scope) = GcScope::create_root();
            let mut gc = GcScope::new(&mut gc, &mut scope);
            let mut agent = Agent::new(
                AgentOptions {
                    print_internals,
                    ..AgentOptions::default()
                },
                &DefaultHostHooks,
            );
            initialize_default_realm(&mut agent, gc.reborrow());
            let source_text = String::from_static_str(&mut agent, text, gc.nogc());
            let value = agent
                .run_script(source_text.unbind(), gc.reborrow())
                .unwrap()
                .unbind();
            let Ok(text) = String::try_from(value) else {
                panic!("the script ends with a String");
            };
            text.to_string_lossy_(&agent).into_owned()
        }
        let script = r#"
            function t(v) { var r = ''; if (typeof v === 'number') r += 'n'; if (typeof v !== 'string') r += 's'; if (typeof v == 'object') r += 'o'; if (typeof v != 'function') r += 'f'; return r; }
            function u(v) { return [-v, ~v, +v, - -v, ~~v, 1 / -v].join(); }
            function s(v) { var q = v, a = q++, b = ++q, c = q--, d = --q; return [a, b, c, d, q].join(); }
            function l(v, w) { return [v || w, v && w, v ?? w].map(String).join(); }
            function k(v) { var n = 0; var r = v || (n++, 'r'); r = v && (n++, 'r'); r = v ?? (n++, 'r'); return n + String(r); }
            var vals = [0, 1, -0, 2.5, 9007199254740991, '7', '', 'x', null, undefined, true, false, NaN], out = [];
            for (var i = 0; i < vals.length; i++) { var v = vals[i]; out.push(t(v) + '|' + u(v) + '|' + s(v) + '|' + l(v, 'R') + '|' + k(v)); }
            out.push(t(function () {}) + t({}) + t(Symbol.iterator) + t(1n) + (typeof missingName === 'undefined') + (typeof missingName !== 'undefined'));
            out.push([-1n, ~1n, (function () { var b = 5n; return [b++, ++b, b]; })()].join());
            out.push((function () { try { return +1n; } catch (e) { return e.name; } })() + (function () { var y = Symbol(); try { return y++; } catch (e) { return e.name; } })());
            out.join(';');
        "#;
        let expected = "nsf|0,-1,0,0,0,-Infinity|0,2,2,0,0|R,0,0|10;nsf|-1,-2,1,1,1,-1|1,3,3,1,1|1,R,1|11;nsf|0,-1,0,0,0,Infinity|0,2,2,0,0|R,0,0|10;nsf|-2.5,-3,2.5,2.5,2,-0.4|2.5,4.5,4.5,2.5,2.5|2.5,R,2.5|12.5;nsf|-9007199254740991,0,9007199254740991,9007199254740991,-1,-1.1102230246251568e-16|9007199254740991,9007199254740992,9007199254740992,9007199254740990,9007199254740990|9007199254740991,R,9007199254740991|19007199254740991;f|-7,-8,7,7,7,-0.14285714285714285|7,9,9,7,7|7,R,7|17;f|0,-1,0,0,0,-Infinity|0,2,2,0,0|R,,|1;f|NaN,-1,NaN,NaN,0,NaN|NaN,NaN,NaN,NaN,NaN|x,R,x|1x;sof|0,-1,0,0,0,-Infinity|0,2,2,0,0|R,null,R|2r;sf|NaN,-1,NaN,NaN,0,NaN|NaN,NaN,NaN,NaN,NaN|R,undefined,R|2r;sf|-1,-2,1,1,1,-1|1,3,3,1,1|true,R,true|1true;sf|0,-1,0,0,0,-Infinity|0,2,2,0,0|R,false,false|1false;nsf|NaN,-1,NaN,NaN,0,NaN|NaN,NaN,NaN,NaN,NaN|R,NaN,NaN|1NaN;ssofsfsftruefalse;-1,-2,5,7,7;TypeErrorTypeError";
        assert_eq!(run(false, script), expected, "printing nothing");
        assert_eq!(run(true, script), expected, "printing what it executes");
    }
}

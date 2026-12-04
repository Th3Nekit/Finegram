// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

use crate::engine::CallEnvironment;
use crate::hashing::AHashMap;
#[cfg(feature = "regexp")]
use oxc_ast::ast::RegExpFlags;
use oxc_ast::ast::{self, LabelIdentifier, Statement};
use oxc_semantic::{AstNodes, ScopeId, Scoping};
use oxc_span::GetSpan;
use wtf8::Wtf8Buf;

#[cfg(feature = "regexp")]
use crate::ecmascript::RegExp;
use crate::{
    ecmascript::{
        Agent, BigInt, CompileFunctionBodyData, FunctionAstRef, FunctionTemplate, Number,
        ObjectShape, PropertyKey, PropertyLookupCache, SourceCode, String, Value,
    },
    engine::{
        Executable, FunctionExpression, Instruction, NoGcScope,
        bytecode::{
            bytecode_compiler::finaliser_stack::{
                compile_array_destructuring_exit, compile_if_statement_exit, compile_loop_exit,
                compile_stack_variable_exit, compile_sync_iterator_exit,
            },
            executable::ArrowFunctionExpression,
        },
    },
};

use super::{
    executable_context::ExecutableContext,
    finaliser_stack::{
        ControlFlowFinallyEntry, ControlFlowStackEntry, compile_async_iterator_exit,
        compile_iterator_pop,
    },
    function_declaration_instantiation,
    kept_captures::kept_captures,
    parsed_string_to_wtf8, string_literal_to_wtf8,
};

pub(crate) type IndexType = u16;

/// What a stack slot that is found by a name holds.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum StackSlotOf {
    /// A variable that the code keeps in the slot.
    Variable(oxc_semantic::SymbolId),
    /// The arguments object of the function
    /// ([`CompileContext::arguments_slot`]).
    Arguments,
    /// The value of a variable of an enclosing function, once the call has
    /// read it ([`CompileContext::kept_capture_slot`]).
    KeptCapture(oxc_semantic::SymbolId),
}

#[derive(Debug, Clone, Copy)]
pub(crate) enum NamedEvaluationParameter {
    /// Name is in the result register.
    ///
    /// The name can be clobbered by the named evaluation.
    Result,
    /// Name is at the top of the stack.
    ///
    /// The name must not be clobbered by the named evaluation.
    Stack,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord)]
#[repr(transparent)]
pub(crate) struct JumpIndex {
    pub(crate) index: usize,
}

/// GeneratorKind of the currently compiled code.
///
/// This affects generator yield and return behaviour.
#[derive(PartialEq, Eq)]
pub(crate) enum GeneratorKind {
    Sync,
    Async,
}

/// Context for bytecode compilation.
///
/// The lifetimes on this context are:
/// - `'agent`: The lifetime of the Agent, which owns the heap.
/// - `'script`: The lifetime of the oxc Program struct which contains the AST.
/// - `'gc`: The garbage collector marker lifetime, needed for tracking garbage
///   collected data lifetime.
/// - `'scope`: The Javascript scope marker lifetime, only here because `gc`
///   tracks it.
pub(crate) struct CompileContext<'agent, 'script, 'gc, 'scope> {
    executable: ExecutableContext<'agent, 'gc, 'scope>,
    source_code: SourceCode<'gc>,
    /// Scope analysis of the program being compiled.
    scoping: &'script Scoping,
    /// The AST nodes of the program being compiled.
    nodes: &'script AstNodes<'script>,
    /// NamedEvaluation name parameter
    pub(super) name_identifier: Option<NamedEvaluationParameter>,
    /// If true, indicates that all bindings being created are lexical.
    ///
    /// Otherwise, all bindings being created are variable scoped.
    pub(super) lexical_binding_state: bool,
    /// `?.` chain jumps that were present in a chain expression.
    pub(super) optional_chains: Option<Vec<JumpIndex>>,
    /// In a `(a?.b).unbind()?.bind(gc.nogc()).()` chain the evaluation of `(a?.b)` must be considered a
    /// reference.
    pub(super) is_call_optional_chain_this: bool,
    /// Stores data needed to generate control flow graph transition points.
    control_flow_stack: Vec<ControlFlowStackEntry<'script>>,
    /// Stores a stack of variables on the stack that are accessed by stack
    /// slot.
    /// What is kept in stack slots under names, each with its slot.
    stack_variables: Vec<(StackSlotOf, u32)>,
    /// The stack slot of the arguments object of the function being
    /// compiled, where it is kept in one, with the function's scope:
    /// nothing finds it by its name then, and a reference to `arguments`
    /// reads the slot.
    arguments_slot: Option<(u32, oxc_semantic::ScopeId)>,
    /// GeneratorKind of the currently compiled code.
    ///
    /// This affects generator yield and return behaviour.
    generator_kind: Option<GeneratorKind>,
    /// Whether the running execution context is strict while this code runs:
    /// the \[\[Strict]] of the function, script or eval being compiled. Nested
    /// functions created by this code inherit it.
    runtime_strict: bool,
    /// Set when the code uses syntax the compiler does not support; the
    /// finished executable then panics when run.
    unsupported: Option<&'static str>,
    /// True while a function body other than a concise arrow body is
    /// compiled: nothing observes its completion values, unlike those of
    /// Script or eval code, so the result register may be left empty or stale
    /// between statements.
    pub(super) discard_completion: bool,
    /// The addition that is the left operand of one whose chain of
    /// additions was looked through for a String
    /// (`compile_concatenation_chain`): its own chain is what was looked
    /// through, less the last operand, and is not looked through again.
    pub(super) addition_looked_through: Option<oxc_span::Span>,
    /// Where the code assigns to each variable that was asked about
    /// ([`CompileContext::assigns_within`]): the spans of the references
    /// that write it, in the order of the source.
    writes_of_variables: AHashMap<oxc_semantic::SymbolId, Box<[(u32, u32)]>>,
}

#[cfg(test)]
thread_local! {
    /// The additions that `compile_concatenation_chain` looked at on this
    /// thread: counted for the test that holds the work to their number.
    pub(super) static ADDITIONS_LOOKED_AT: core::cell::Cell<usize> =
        const { core::cell::Cell::new(0) };
    /// The references of variables that [`CompileContext::assigns_within`]
    /// looked at on this thread: counted for the test that holds the work
    /// to the number of references.
    pub(super) static REFERENCES_VISITED: core::cell::Cell<usize> =
        const { core::cell::Cell::new(0) };
}

impl<'agent, 'script, 'gc, 'scope> CompileContext<'agent, 'script, 'gc, 'scope> {
    pub(crate) fn new(
        agent: &'agent mut Agent,
        source_code: SourceCode<'gc>,
        scoping: &'script Scoping,
        nodes: &'script AstNodes<'script>,
        gc: NoGcScope<'gc, 'scope>,
    ) -> Self {
        Self {
            executable: ExecutableContext::new(agent, gc),
            source_code,
            scoping,
            nodes,
            name_identifier: None,
            lexical_binding_state: false,
            optional_chains: None,
            is_call_optional_chain_this: false,
            control_flow_stack: Vec::new(),
            stack_variables: Vec::new(),
            arguments_slot: None,
            generator_kind: None,
            runtime_strict: false,
            unsupported: None,
            discard_completion: false,
            addition_looked_through: None,
            writes_of_variables: AHashMap::default(),
        }
    }

    /// Whether the code assigns to the variable `symbol` anywhere within
    /// the span `within`: an assignment, an update, a pattern or a loop
    /// head that writes it there.
    ///
    /// The references of the variable are looked at once, the first time
    /// it is asked about, and those that write it kept in the order of the
    /// source; every question after that is a search among them. Looking
    /// at all of them for each question made compiling a function the
    /// square of the uses of one local: `o.a = 1` a few thousand times
    /// over asked a few thousand times about a few thousand references.
    pub(super) fn assigns_within(
        &mut self,
        symbol: oxc_semantic::SymbolId,
        within: oxc_span::Span,
    ) -> bool {
        let (scoping, nodes) = (self.scoping, self.nodes);
        let writes = self.writes_of_variables.entry(symbol).or_insert_with(|| {
            let mut writes: Vec<(u32, u32)> = scoping
                .get_resolved_references(symbol)
                .filter_map(|reference| {
                    #[cfg(test)]
                    REFERENCES_VISITED.with(|visited| visited.set(visited.get() + 1));
                    reference.is_write().then(|| {
                        let at = nodes.get_node(reference.node_id()).kind().span();
                        (at.start, at.end)
                    })
                })
                .collect();
            writes.sort_unstable();
            writes.into_boxed_slice()
        });
        // The first that starts in the span and those after it that start
        // there too: each is a name, and none of them holds another.
        let first = writes.partition_point(|&(start, _)| start < within.start);
        writes[first..]
            .iter()
            .take_while(|&&(start, _)| start <= within.end)
            .any(|&(_, end)| end <= within.end)
    }

    /// Set the strictness of the running execution context while this code
    /// runs.
    pub(crate) fn set_runtime_strict(&mut self, strict: bool) {
        self.runtime_strict = strict;
    }

    /// Returns the strictness of the running execution context while this
    /// code runs.
    pub(crate) fn is_runtime_strict(&self) -> bool {
        self.runtime_strict
    }

    /// Mark the code as using unsupported syntax: the executable is replaced
    /// with one that panics when run.
    pub(crate) fn mark_unsupported(&mut self, message: &'static str) {
        if self.unsupported.is_none() {
            self.unsupported = Some(message);
        }
    }

    /// Compile a function defined in this code into its own executable.
    ///
    /// The function's \[\[Strict]] is the strictness of the code creating it or
    /// its own "use strict" directive, as OrdinaryFunctionCreate computes it.
    pub(crate) fn compile_nested_function(
        &mut self,
        ast: FunctionAstRef<'script>,
    ) -> FunctionTemplate<'gc> {
        self.compile_nested_function_of(ast, false)
    }

    /// [`CompileContext::compile_nested_function`] for a function that is
    /// or is not an element of a class. One that is, is strict whatever the
    /// code that creates it is: all parts of a ClassDeclaration or a
    /// ClassExpression are strict mode code.
    pub(crate) fn compile_nested_function_of(
        &mut self,
        ast: FunctionAstRef<'script>,
        class_element: bool,
    ) -> FunctionTemplate<'gc> {
        let is_strict = class_element
            || self.runtime_strict
            || ast.ecmascript_code().has_use_strict_directive();
        let is_lexical = matches!(
            ast,
            FunctionAstRef::Arrow(_) | FunctionAstRef::AsyncArrow(_)
        );
        let source_code = self.source_code;
        let (scoping, nodes) = (self.scoping, self.nodes);
        let (agent, gc) = self.get_agent_and_gc();
        let executable = Executable::compile_function_body(
            agent,
            CompileFunctionBodyData {
                ast,
                source_code,
                scoping,
                nodes,
                is_strict,
                is_lexical,
            },
            gc,
        );
        let mut template = FunctionTemplate::from_ast(ast, Some(executable));
        template.has_use_strict_directive |= class_element;
        template
    }

    /// Compile a function defined in this code into the record that the
    /// instructions creating its closures read.
    pub(crate) fn compile_function_expression(
        &mut self,
        function: &'script ast::Function<'script>,
        identifier: Option<NamedEvaluationParameter>,
    ) -> FunctionExpression<'gc> {
        self.compile_function_expression_of(function, identifier, false)
    }

    /// [`CompileContext::compile_function_expression`] for a method, a
    /// getter or a setter of a class, which is strict mode code.
    pub(crate) fn compile_class_method(
        &mut self,
        function: &'script ast::Function<'script>,
        identifier: Option<NamedEvaluationParameter>,
    ) -> FunctionExpression<'gc> {
        self.compile_function_expression_of(function, identifier, true)
    }

    fn compile_function_expression_of(
        &mut self,
        function: &'script ast::Function<'script>,
        identifier: Option<NamedEvaluationParameter>,
        class_element: bool,
    ) -> FunctionExpression<'gc> {
        let template =
            self.compile_nested_function_of(FunctionAstRef::from(function), class_element);
        let binding_name = function
            .id
            .as_ref()
            .map(|id| self.create_string(id.name.as_str()));
        FunctionExpression {
            template,
            identifier,
            binding_name,
            is_expression: function.is_expression(),
            is_declaration: function.is_declaration(),
        }
    }

    /// Set the compile context to be a type of generator.
    ///
    /// This affects generator yield and return behaviour.
    pub(crate) fn set_generator_kind(&mut self, kind: GeneratorKind) {
        self.generator_kind = Some(kind);
    }

    /// Returns true if we're compiling a generator (sync or async).
    pub(crate) fn is_generator(&self) -> bool {
        self.generator_kind.is_some()
    }

    /// Returns true if we're compiling an asynchronous generator.
    pub(crate) fn is_async_generator(&self) -> bool {
        self.generator_kind == Some(GeneratorKind::Async)
    }

    /// Get exclusive access to the Agent, and the GC scope, through the context.
    pub(crate) fn get_agent_and_gc(&mut self) -> (&mut Agent, NoGcScope<'gc, 'scope>) {
        self.executable.get_agent_and_gc()
    }

    /// Get shared access to the Agent through the context.
    pub(crate) fn get_agent(&self) -> &Agent {
        self.executable.get_agent()
    }

    /// Get the SourceCode being compiled.
    pub(crate) fn get_source_code(&self) -> SourceCode<'gc> {
        self.source_code
    }

    /// Whether the code being compiled is a Script's: its outermost scope
    /// is then the global scope.
    pub(crate) fn is_script(&self) -> bool {
        self.source_code.is_script(self.get_agent())
    }

    /// Scope analysis of the program being compiled.
    pub(crate) fn scoping(&self) -> &'script Scoping {
        self.scoping
    }

    /// The AST nodes of the program being compiled.
    pub(crate) fn nodes(&self) -> &'script AstNodes<'script> {
        self.nodes
    }

    /// Returns true if the given ScopeId contains direct eval.
    pub(crate) fn scope_contains_direct_eval(&self, scope: ScopeId) -> bool {
        let scoping = self.scoping;
        let flags = scoping.scope_flags(scope);
        flags.contains_direct_eval()
    }

    /// Get exclusive access to the Agent through the context as mutable.
    pub(crate) fn get_agent_mut(&mut self) -> &mut Agent {
        self.executable.get_agent_mut()
    }

    /// Create a property lookup cache for a JavaScript String.
    pub(crate) fn create_property_lookup_cache(
        &mut self,
        identifier: PropertyKey<'gc>,
    ) -> PropertyLookupCache<'gc> {
        self.executable.create_property_lookup_cache(identifier)
    }

    /// Create a new JavaScript BigInt from a bigint literal and radix.
    pub(crate) fn create_bigint(&mut self, literal: &str, radix: u32) -> BigInt<'gc> {
        self.executable.create_bigint(literal, radix)
    }

    /// Create a new JavaScript Number from an f64.
    pub(crate) fn create_number(&mut self, value: f64) -> Number<'gc> {
        self.executable.create_number(value)
    }

    /// Create a new JavaScript PropertyKey from a string literal.
    pub(crate) fn create_property_key(&mut self, literal: &str) -> PropertyKey<'gc> {
        self.executable.create_property_key(literal)
    }

    /// Create a new JavaScript RegExp from a RegExp literal and flags.
    #[cfg(feature = "regexp")]
    pub(crate) fn create_regexp(&mut self, literal: &str, flags: RegExpFlags) -> RegExp<'gc> {
        self.executable.create_regexp(literal, flags)
    }

    /// Create a new JavaScript String from a string literal.
    pub(crate) fn create_string(&mut self, literal: &str) -> String<'gc> {
        self.executable.create_string(literal)
    }

    /// Create the String value of an untagged template literal's text.
    pub(super) fn create_template_string(&mut self, quasi: &ast::TemplateElement) -> String<'gc> {
        let cooked = quasi
            .value
            .cooked
            .as_ref()
            .expect("an untagged template literal has no invalid escapes")
            .as_str();
        if quasi.lone_surrogates {
            let (agent, gc) = self.get_agent_and_gc();
            parsed_string_to_wtf8(agent, cooked, true, gc)
        } else {
            self.create_string(cooked)
        }
    }

    /// Create a new JavaScript String from an owned string.
    pub(super) fn create_string_from_owned(&mut self, owned: std::string::String) -> String<'gc> {
        self.executable.create_string_from_owned(owned)
    }

    /// Create a new JavaScript String from an owned Wtf8Buf.
    #[expect(dead_code)]
    pub(super) fn create_string_from_wtf8_buf(&mut self, buf: Wtf8Buf) -> String<'gc> {
        self.executable.create_string_from_wtf8_buf(buf)
    }

    /// Enter a labelled statement.
    pub(super) fn enter_label(
        &mut self,
        label: &'script LabelIdentifier<'script>,
    ) -> LabelledStatement {
        self.control_flow_stack
            .push(ControlFlowStackEntry::LabelledStatement {
                label,
                incoming_control_flows: None,
            });
        LabelledStatement
    }

    /// Exit a labelled statement. Returns true if a break targets the label,
    /// which makes the end of the labelled statement reachable.
    pub(super) fn exit_label(&mut self, st: LabelledStatement) -> bool {
        core::mem::forget(st);
        let Some(ControlFlowStackEntry::LabelledStatement {
            label: _,
            incoming_control_flows,
        }) = self.control_flow_stack.pop()
        else {
            unreachable!()
        };
        if let Some(incoming_control_flows) = incoming_control_flows {
            incoming_control_flows.compile(&mut self.executable);
            true
        } else {
            false
        }
    }

    /// Enter a lexical scope.
    pub(super) fn enter_lexical_scope(&mut self) -> LexicalScope {
        self.add_instruction(Instruction::EnterDeclarativeEnvironment);
        self.control_flow_stack
            .push(ControlFlowStackEntry::LexicalScope);
        LexicalScope
    }

    /// Exit a lexical scope.
    fn exit_lexical_scope(&mut self, scope: LexicalScope) {
        core::mem::forget(scope);
        let entry = self.control_flow_stack.pop();
        debug_assert!(matches!(entry, Some(ControlFlowStackEntry::LexicalScope)));
        if self.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        self.add_instruction(Instruction::ExitDeclarativeEnvironment);
    }

    pub(super) fn get_variable_stack_index(&self, symbol: oxc_semantic::SymbolId) -> Option<u32> {
        self.stack_variables
            .iter()
            .find(|(s, _)| *s == StackSlotOf::Variable(symbol))
            .map(|(_, i)| *i)
    }

    /// The stack slot in which the function being compiled keeps the value
    /// of `symbol`, a variable of an enclosing function, once it has read
    /// it: see `kept_captures`.
    pub(super) fn kept_capture_slot(&self, symbol: oxc_semantic::SymbolId) -> Option<IndexType> {
        self.stack_variables
            .iter()
            .find(|(s, _)| *s == StackSlotOf::KeptCapture(symbol))
            .and_then(|(_, i)| IndexType::try_from(*i).ok())
    }

    /// A stack slot that keeps the value of `symbol`, a variable of an
    /// enclosing function, for the rest of a call once the call has read
    /// it: undefined, which is nothing kept, until then.
    fn push_kept_capture(&mut self, symbol: oxc_semantic::SymbolId) -> StackVariable {
        self.add_instruction_with_constant(Instruction::LoadConstant, Value::Undefined);
        let idx = self.executable.push_stack();
        self.stack_variables
            .push((StackSlotOf::KeptCapture(symbol), idx));
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackValue);
        StackVariable
    }

    /// The stack slot that a reference to `arguments` reads, where the
    /// arguments object of the function being compiled is kept in one and
    /// the reference is to it. `declared` is the symbol that the semantic
    /// analysis resolved the reference to, if any: it knows nothing of the
    /// arguments object, so a name `arguments` declared outside the
    /// function (a `var arguments` of the script or of an enclosing
    /// function) is what it finds for a reference that is to the function's
    /// own arguments object. Only a declaration inside the function, in a
    /// block of it, is something else.
    pub(super) fn arguments_slot(&self, declared: Option<oxc_semantic::SymbolId>) -> Option<u32> {
        let (slot, function_scope) = self.arguments_slot?;
        if let Some(symbol) = declared {
            let scoping = self.scoping();
            let mut scope = Some(scoping.symbol_scope_id(symbol));
            while let Some(current) = scope {
                if current == function_scope {
                    return None;
                }
                scope = scoping.scope_parent_id(current);
            }
        }
        Some(slot)
    }

    /// Keeps the arguments object of the function whose scope is
    /// `function_scope`, which is in the result register, in a stack slot of
    /// its own for the rest of the function.
    pub(super) fn push_arguments_stack_variable(
        &mut self,
        function_scope: oxc_semantic::ScopeId,
    ) -> StackVariable {
        self.add_instruction(Instruction::Load);
        let idx = self.executable.push_stack();
        self.stack_variables.push((StackSlotOf::Arguments, idx));
        self.arguments_slot = Some((idx, function_scope));
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackValue);
        StackVariable
    }

    /// Generate a StackValue from thin air to mark an existing value on the
    /// stack.
    pub(super) fn mark_stack_value(&mut self) -> StackValue {
        let _ = self.executable.push_stack();
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackValue);
        StackValue
    }

    /// Forget a StackValue.
    fn pop_stack_value(&mut self, var: StackValue) {
        core::mem::forget(var);
        let entry = self.control_flow_stack.pop();
        debug_assert!(matches!(entry, Some(ControlFlowStackEntry::StackValue)));
        self.executable.pop_stack();
    }

    /// Load the current result onto the stack as a StackValue.
    pub(super) fn load_to_stack(&mut self) -> StackValue {
        self.add_instruction(Instruction::Load);
        let _ = self.executable.push_stack();
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackValue);
        StackValue
    }

    /// Load a constant onto the stack as a StackValue.
    pub(super) fn load_constant_to_stack(&mut self, constant: impl Into<Value<'gc>>) -> StackValue {
        self.add_instruction_with_constant(Instruction::LoadConstant, constant);
        let _ = self.executable.push_stack();
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackValue);
        StackValue
    }

    /// Load a copy of the current result onto the stack as a StackValue.
    pub(super) fn load_copy_to_stack(&mut self) -> StackValue {
        self.add_instruction(Instruction::LoadCopy);
        let _ = self.executable.push_stack();
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackValue);
        StackValue
    }

    /// Add a lexical variable. These variables must not escape the scope via
    /// callback capture or exports.
    pub(super) fn push_stack_variable(
        &mut self,
        symbol: oxc_semantic::SymbolId,
        value_in_result_register: bool,
    ) -> StackVariable {
        if value_in_result_register {
            self.add_instruction(Instruction::Load);
        } else {
            self.add_instruction_with_constant(Instruction::LoadConstant, Value::Undefined);
        }
        let idx = self.executable.push_stack();
        self.stack_variables
            .push((StackSlotOf::Variable(symbol), idx));
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackValue);
        StackVariable
    }

    /// A stack variable whose slot holds its value before the code starts: a
    /// parameter that the call itself puts there
    /// (Executable::stack_parameters). Nothing is compiled for it.
    pub(super) fn push_filled_stack_variable(
        &mut self,
        symbol: oxc_semantic::SymbolId,
    ) -> StackVariable {
        let idx = self.executable.push_stack();
        self.stack_variables
            .push((StackSlotOf::Variable(symbol), idx));
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackValue);
        StackVariable
    }

    /// Pop a lexical variable.
    fn pop_stack_variable(&mut self, var: StackVariable) {
        core::mem::forget(var);
        let entry = self.control_flow_stack.pop();
        debug_assert!(matches!(entry, Some(ControlFlowStackEntry::StackValue)));
        if let Some((StackSlotOf::Arguments, _)) = self.stack_variables.pop() {
            self.arguments_slot = None;
        }
        self.executable.pop_stack();
        if self.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        compile_stack_variable_exit(&mut self.executable);
    }

    /// Add a result value onto the stack. This is an unnameable variable on the
    /// stack.
    pub(super) fn push_stack_result_value(
        &mut self,
        value: Option<impl Into<Value<'gc>>>,
    ) -> StackResultValue {
        if let Some(value) = value {
            self.add_instruction_with_constant(Instruction::LoadConstant, value.into());
        } else {
            self.add_instruction(Instruction::Load);
        }
        let stack_slot = self.executable.push_stack();
        self.control_flow_stack
            .push(ControlFlowStackEntry::StackResultValue);
        StackResultValue { stack_slot }
    }

    fn pop_stack_result_value(&mut self, result: StackResultValue) {
        core::mem::forget(result);
        let entry = self.control_flow_stack.pop();
        debug_assert!(matches!(
            entry,
            Some(ControlFlowStackEntry::StackResultValue)
        ));
        self.executable.pop_stack();
    }

    /// Reset the runtime stack to the depth that CompileContext thinks it should be.
    ///
    /// This should be performed when a thrown error is caught by a catch block
    /// and control flow returns to user-provided code that indirectly relies on
    /// the stack depth matching CompileContext's tracking. This particularly
    /// happens with StackVariables.
    pub(crate) fn reset_stack_depth(&mut self) {
        self.executable.add_instruction_with_immediate(
            Instruction::TruncateStack,
            self.executable.stack_depth(),
        );
    }

    /// Enter a private environment scope.
    pub(super) fn enter_private_scope(&mut self, private_name_count: usize) -> PrivateScope {
        self.add_instruction_with_immediate(
            Instruction::EnterPrivateEnvironment,
            private_name_count,
        );
        self.control_flow_stack
            .push(ControlFlowStackEntry::PrivateScope);
        PrivateScope
    }

    /// Enter a private environment scope.
    fn exit_private_scope(&mut self, scope: PrivateScope) {
        core::mem::forget(scope);
        let entry = self.control_flow_stack.pop();
        debug_assert!(matches!(entry, Some(ControlFlowStackEntry::PrivateScope)));
        if self.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        self.add_instruction(Instruction::ExitPrivateEnvironment);
    }

    /// Enter a class static initialiser.
    pub(super) fn enter_class_static_block(&mut self) -> ClassStaticBlock {
        self.add_instruction(Instruction::EnterClassStaticElementEnvironment);
        self.control_flow_stack
            .push(ControlFlowStackEntry::LexicalScope);
        self.control_flow_stack
            .push(ControlFlowStackEntry::VariableScope);
        ClassStaticBlock
    }

    /// Exit a lexical scope.
    fn exit_class_static_block(&mut self, scope: ClassStaticBlock) {
        core::mem::forget(scope);
        let entry = self.control_flow_stack.pop();
        debug_assert!(matches!(entry, Some(ControlFlowStackEntry::VariableScope)));
        let entry = self.control_flow_stack.pop();
        debug_assert!(matches!(entry, Some(ControlFlowStackEntry::LexicalScope)));
        if self.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        self.add_instruction(Instruction::ExitVariableEnvironment);
        self.add_instruction(Instruction::ExitDeclarativeEnvironment);
    }

    /// Enter a try-catch block.
    #[must_use]
    pub(super) fn enter_try_catch_block(&mut self) -> TryCatchBlock {
        let jump_to_catch =
            self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget);
        self.control_flow_stack
            .push(ControlFlowStackEntry::CatchBlock);
        TryCatchBlock(jump_to_catch)
    }

    /// Exit a try-catch block.
    fn exit_try_catch_block(&mut self, block: TryCatchBlock) {
        core::mem::forget(block);
        let Some(ControlFlowStackEntry::CatchBlock) = self.control_flow_stack.pop() else {
            unreachable!()
        };
        if self.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        self.add_instruction(Instruction::PopExceptionJumpTarget);
    }

    /// Enter a try-finally block.
    pub(super) fn enter_try_finally_block(&mut self) -> TryFinallyBlock {
        let jump_to_catch =
            self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget);
        self.control_flow_stack
            .push(ControlFlowStackEntry::TryFinallyBlock {
                jump_to_catch,
                incoming_control_flows: None,
            });
        TryFinallyBlock
    }

    /// Exit a try-finally block.
    fn exit_try_finally_block(
        &mut self,
        b: TryFinallyBlock,
        block: &'script ast::BlockStatement<'script>,
        jump_over_catch_blocks: Option<JumpIndex>,
    ) {
        core::mem::forget(b);
        let Some(ControlFlowStackEntry::TryFinallyBlock {
            jump_to_catch,
            incoming_control_flows,
        }) = self.control_flow_stack.pop()
        else {
            unreachable!()
        };
        // Compile all finally-block variants here.
        // If we have a jump coming from the end of our try block, jumping over
        // the catch block then we'll put all of our abrupt completion paths
        // here, after the catch block, to make sure the normal control flow
        // only jumps once.
        if let Some(jump_over_catch_blocks) = jump_over_catch_blocks {
            let jump_to_finally_from_catch_end = if !self.is_unreachable() {
                // If the preceding catch block's end isn't unreachable, we
                // have to make sure that any fallthrough from it goes into the
                // normal finally-flow.
                Some(self.add_instruction_with_jump_slot(Instruction::Jump))
            } else {
                None
            };
            self.compile_abrupt_finally_blocks(block, jump_to_catch, incoming_control_flows);
            // Then compile the normal version: we jump over the catch blocks
            // and other abrupt completions, landing here to perform the
            // finally-work before continuing from the try-catch-finally block.
            self.set_jump_target_here(jump_over_catch_blocks);
            if let Some(jump_to_finally_from_catch_end) = jump_to_finally_from_catch_end {
                self.set_jump_target_here(jump_to_finally_from_catch_end);
            }
            // First we have to pop off the special finally-exception target.
            self.add_instruction(Instruction::PopExceptionJumpTarget);

            // Then we compile the finally-block.
            let finally_block = self.enter_finally_block(false);
            let _result = block.compile(self);
            finally_block.exit(self);
            // And continue on our merry way!
        } else {
            // No preceding catch-block exists or the try-block's end is
            // unreachable: this means that the normal code flow is right here,
            // right now, coming from either the lonely try-block or from the
            // end of the catch-block. If we're currently sitting in an
            // unreachable location then it means the normal version of the
            // finally block is not needed at all! Let's check for that.
            let jump_over_abrupt_completions = if !self.is_unreachable() {
                // We are reachable, so let's compile the normal finally-block
                // version here.
                self.add_instruction(Instruction::PopExceptionJumpTarget);
                let finally_block = self.enter_finally_block(false);
                let _result = block.compile(self);
                finally_block.exit(self);

                // We need to jump over the abrupt completion handling blocks,
                // unless of course we're now unreachable here!
                if !self.is_unreachable() {
                    Some(self.add_instruction_with_jump_slot(Instruction::Jump))
                } else {
                    None
                }
            } else {
                // We are unreachable indeed! Since there is no control flow
                // coming here, we don't need to add any control flow going out
                // of here either.
                None
            };

            self.compile_abrupt_finally_blocks(block, jump_to_catch, incoming_control_flows);
            if let Some(jump_over_abrupt_completions) = jump_over_abrupt_completions {
                self.set_jump_target_here(jump_over_abrupt_completions);
            }
        }
    }

    fn compile_abrupt_finally_blocks(
        &mut self,
        block: &'script ast::BlockStatement<'script>,
        jump_to_catch: JumpIndex,
        incoming_control_flows: Option<Box<ControlFlowFinallyEntry<'script>>>,
    ) {
        // TODO: there's a possible optimisation here to find an incoming
        // control flow from a directly preceding Jump instruction, and
        // generating that control flow block here directly.
        // A catch-version of finally stores the caught error and rethrows
        // it after performing the finally-work.
        self.set_jump_target_here(jump_to_catch);

        self.reset_stack_depth();

        // Compile the finally-block...
        let finally_block = self.enter_finally_block(true);
        let _result = block.compile(self);
        finally_block.exit(self);
        // ... and rethrow the error.
        let end_of_finally_block_is_unreachable = self.is_unreachable();
        if !end_of_finally_block_is_unreachable {
            self.add_instruction(Instruction::Throw);
        }

        // Then, for each incoming control flow (break or continue), we need to
        // generate a finally block for them as well.
        if let Some(incoming_control_flows) = incoming_control_flows {
            for (break_source, label) in incoming_control_flows.breaks {
                // Make the original break jump here.
                self.set_jump_target_here(break_source);
                // Exit from the finally-block's grasp.
                self.add_instruction(Instruction::PopExceptionJumpTarget);

                // Compile the finally-block...
                let finally_block = self.enter_finally_block(false);
                let _result = block.compile(self);
                finally_block.exit(self);

                // ... then send the break on to its real target.
                if !end_of_finally_block_is_unreachable {
                    self.compile_break(label);
                }
            }

            for (continue_source, label) in incoming_control_flows.continues {
                // Make the original continue jump here.
                self.set_jump_target_here(continue_source);
                // Exit from the finally-block's grasp.
                self.add_instruction(Instruction::PopExceptionJumpTarget);

                // Compile the finally-block...
                let finally_block = self.enter_finally_block(false);
                let _result = block.compile(self);
                finally_block.exit(self);

                // ... then send the continue on to its real target.
                if !end_of_finally_block_is_unreachable {
                    self.compile_continue(label);
                }
            }

            if !incoming_control_flows.returns.is_empty() {
                for return_source in incoming_control_flows.returns {
                    self.set_jump_target_here(return_source);
                }
                self.add_instruction(Instruction::PopExceptionJumpTarget);

                // Compile the finally-block...
                let finally_block = self.enter_finally_block(false);
                let _result = block.compile(self);
                finally_block.exit(self);

                // ... then send the return on to its real target.
                if !end_of_finally_block_is_unreachable {
                    // Note: at this point we shouldn't inject a new Await here
                    // anymore, hence we pass false as `has_param`.
                    self.compile_return(false);
                }
            }
        }
    }

    /// Enter an if-statement; `UpdateEmpty(V, undefined)` must be performed at
    /// the end of the statement.
    pub(super) fn enter_if_statement(&mut self) -> IfStatement {
        self.control_flow_stack
            .push(ControlFlowStackEntry::IfStatement);
        IfStatement
    }

    /// Enter an if-statement; `UpdateEmpty(V, undefined)` must be performed at
    /// the end of the statement.
    ///
    /// Note: if we statically know a result exists, then the UpdateEmpty work
    /// can be skipped. The `has_result` boolean parameter is used for this.
    fn exit_if_statement(&mut self, st: IfStatement, has_result: bool) {
        core::mem::forget(st);
        let Some(ControlFlowStackEntry::IfStatement) = self.control_flow_stack.pop() else {
            unreachable!()
        };
        if !self.is_unreachable() && !has_result {
            compile_if_statement_exit(&mut self.executable);
        }
    }

    /// Enter a finally block; a result value is present in the result register
    /// and must be stored onto the stack. When the block is exited, the result
    /// must be popped off the stack (and taken as the result of the
    /// fall-through case).
    pub(super) fn enter_finally_block(&mut self, has_result: bool) -> FinallyBlock {
        self.control_flow_stack
            .push(ControlFlowStackEntry::FinallyBlock);
        if !has_result {
            // Our result might be empty currently; loading directly would
            // crash.
            self.add_instruction_with_constant(Instruction::LoadConstant, Value::Undefined);
            self.add_instruction(Instruction::UpdateEmpty);
        }
        self.add_instruction(Instruction::Load);
        let _ = self.executable.push_stack();
        FinallyBlock
    }

    /// Exit a finally block; a result value is present on the stack and must
    /// be returned into the result register in the fall-through case.
    fn exit_finally_block(&mut self) {
        let Some(ControlFlowStackEntry::FinallyBlock) = self.control_flow_stack.pop() else {
            unreachable!()
        };
        self.executable.pop_stack();
        if !self.is_unreachable() {
            self.add_instruction(Instruction::Store);
        }
    }

    /// Enter a for, for-in, or while loop.
    #[must_use]
    pub(super) fn enter_loop(
        &mut self,
        label_set: Option<Vec<&'script LabelIdentifier<'script>>>,
    ) -> Loop {
        self.control_flow_stack.push(ControlFlowStackEntry::Loop {
            label_set,
            incoming_control_flows: None,
        });
        Loop::Enumerator(self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget))
    }

    /// Exit a for, for-in, or while loop.
    fn exit_loop(&mut self, continue_target: JumpIndex) {
        let Some(ControlFlowStackEntry::Loop {
            label_set: _,
            incoming_control_flows,
        }) = self.control_flow_stack.pop()
        else {
            unreachable!()
        };
        if let Some(incoming_control_flows) = incoming_control_flows {
            incoming_control_flows.compile(
                continue_target,
                compile_loop_exit,
                &mut self.executable,
            );
        } else if !self.is_unreachable() {
            compile_loop_exit(&mut self.executable);
        }
    }

    /// Enter a switch block.
    pub(super) fn enter_switch(
        &mut self,
        label_set: Option<Vec<&'script LabelIdentifier<'script>>>,
    ) -> SwitchBlock {
        self.control_flow_stack.push(ControlFlowStackEntry::Switch {
            label_set,
            incoming_control_flows: None,
        });
        SwitchBlock
    }

    /// Exit a switch block.
    fn exit_switch(&mut self, block: SwitchBlock) {
        core::mem::forget(block);
        let Some(ControlFlowStackEntry::Switch {
            label_set: _,
            incoming_control_flows,
        }) = self.control_flow_stack.pop()
        else {
            unreachable!()
        };
        if let Some(incoming_control_flows) = incoming_control_flows {
            incoming_control_flows.compile(&mut self.executable);
        }
    }

    /// Get an enumerator and push it into the iterator stack, and set up a
    /// catch block to pop the iterator stack on thrown error.
    pub(super) fn push_enumerator(&mut self) -> IteratorStackEntry {
        self.control_flow_stack
            .push(ControlFlowStackEntry::IteratorStackEntry);
        self.add_instruction(Instruction::EnumerateObjectProperties);
        IteratorStackEntry(
            self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget),
        )
    }

    /// Get a sync iterator and push it into the iterator stack, and set up a
    /// catch block to pop the iterator stack on thrown error.
    pub(super) fn push_sync_iterator(&mut self) -> IteratorStackEntry {
        self.control_flow_stack
            .push(ControlFlowStackEntry::IteratorStackEntry);
        self.add_instruction(Instruction::GetIteratorSync);
        IteratorStackEntry(
            self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget),
        )
    }

    /// Get an async iterator and push it into the iterator stack, and set up a
    /// catch block to pop the iterator stack on thrown error.
    pub(super) fn push_async_iterator(&mut self) -> IteratorStackEntry {
        self.control_flow_stack
            .push(ControlFlowStackEntry::IteratorStackEntry);
        self.add_instruction(Instruction::GetIteratorAsync);
        IteratorStackEntry(
            self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget),
        )
    }

    /// Pop the iterator stack and remove its catch handler.
    fn pop_iterator_stack(&mut self, it: IteratorStackEntry) {
        core::mem::forget(it);
        let Some(ControlFlowStackEntry::IteratorStackEntry) = self.control_flow_stack.pop() else {
            unreachable!()
        };
        if !self.is_unreachable() {
            compile_iterator_pop(&mut self.executable);
        }
    }

    /// Enter a for-of loop or array destructuring.
    #[must_use]
    pub(super) fn enter_iterator(
        &mut self,
        label_set: Option<Vec<&'script LabelIdentifier<'script>>>,
    ) -> Loop {
        self.control_flow_stack
            .push(ControlFlowStackEntry::Iterator {
                label_set,
                incoming_control_flows: None,
            });
        Loop::SyncIterator(
            self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget),
        )
    }

    /// Exit a for-of loop or an array destructuring. For array destructuring,
    /// the continue target should be None.
    fn exit_iterator(&mut self, continue_target: JumpIndex) {
        let Some(ControlFlowStackEntry::Iterator {
            label_set: _,
            incoming_control_flows,
        }) = self.control_flow_stack.pop()
        else {
            unreachable!()
        };
        // Note: if we have a continue target it means that this is a for-of
        // loop where UpdateEmpty is performed as the last step in the work
        // before closing the iterator.
        if let Some(incoming_control_flows) = incoming_control_flows {
            incoming_control_flows.compile(
                continue_target,
                compile_sync_iterator_exit,
                &mut self.executable,
            );
        } else if !self.is_unreachable() {
            compile_sync_iterator_exit(&mut self.executable);
        }
    }

    /// Get an iterator for array destructuring and push it into the iterator
    /// stack, and set up a catch block to close the iterator on thrown error.
    #[must_use]
    pub(super) fn enter_array_destructuring(&mut self) -> ArrayDestructuring {
        self.control_flow_stack
            .push(ControlFlowStackEntry::ArrayDestructuring);
        ArrayDestructuring(
            self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget),
        )
    }

    /// Exit array destructuring.
    fn exit_array_destructuring(&mut self, d: ArrayDestructuring) {
        core::mem::forget(d);
        let Some(ControlFlowStackEntry::ArrayDestructuring) = self.control_flow_stack.pop() else {
            unreachable!()
        };
        if !self.is_unreachable() {
            compile_array_destructuring_exit(&mut self.executable);
        }
    }

    /// Enter a for-await-of loop.
    #[must_use]
    pub(super) fn enter_async_iterator(
        &mut self,
        label_set: Option<Vec<&'script LabelIdentifier<'script>>>,
    ) -> Loop {
        self.control_flow_stack
            .push(ControlFlowStackEntry::AsyncIterator {
                label_set,
                incoming_control_flows: None,
            });
        Loop::AsyncIterator(
            self.add_instruction_with_jump_slot(Instruction::PushExceptionJumpTarget),
        )
    }

    /// Exit a for-await-of loop.
    fn exit_async_iterator(&mut self, continue_target: JumpIndex) {
        let Some(ControlFlowStackEntry::AsyncIterator {
            label_set: _,
            incoming_control_flows,
        }) = self.control_flow_stack.pop()
        else {
            unreachable!()
        };
        if let Some(incoming_control_flows) = incoming_control_flows {
            incoming_control_flows.compile(
                continue_target,
                compile_async_iterator_exit,
                &mut self.executable,
            );
        } else if !self.is_unreachable() {
            compile_async_iterator_exit(&mut self.executable);
        }
    }

    /// Compile a break statement targeting optional label.
    ///
    /// This helper injects all necessary finalisers at the break statement
    /// site before jumping to the target. If user-defined finally-blocks are
    /// present in the finaliser stack, the method instead jumps to a
    /// finally-block that ends with a jump to the final target.
    pub(super) fn compile_break(&mut self, label: Option<&'script LabelIdentifier<'script>>) {
        // In a function body the result need not be undefined rather than
        // empty: nothing observes it.
        let mut has_result = self.discard_completion;
        for entry in self.control_flow_stack.iter_mut().rev() {
            if entry.is_break_target_for(label) {
                // Stop iterating the stack when we find our target and push
                // the current instruction pointer as a break source for our
                // target. Label is pushed in as well because finally-blocks
                // need to know about labelled breaks and continues.
                let break_source = self
                    .executable
                    .add_instruction_with_jump_slot(Instruction::Jump);
                entry.add_break_source(label, break_source);
                return;
            }
            // Compile the exit of each intermediate control flow stack entry.
            entry.compile_exit(&mut self.executable, has_result);
            has_result = has_result || entry.sets_result_during_exit();
        }
    }

    /// Compile a continue statement targeting optional label.
    ///
    /// This helper injects all necessary finalisers at the continue statement
    /// site before jumping to the target. If user-defined finally-blocks are
    /// present in the finaliser stack, the method instead jumps to a
    /// finally-block that ends with a jump to the final target.
    pub(super) fn compile_continue(&mut self, label: Option<&'script LabelIdentifier<'script>>) {
        let mut has_result = self.discard_completion;
        for entry in self.control_flow_stack.iter_mut().rev() {
            if entry.is_continue_target_for(label) {
                // Stop iterating the stack when we find our target and push
                // the current instruction pointer as a break source for our
                // target. Label is pushed in as well because finally-blocks
                // need to know about labelled breaks and continues.

                let continue_source = self
                    .executable
                    .add_instruction_with_jump_slot(Instruction::Jump);
                entry.add_continue_source(label, continue_source);
                break;
            }
            // Compile the exit of each intermediate control flow stack entry.
            entry.compile_exit(&mut self.executable, has_result);
            has_result = has_result || entry.sets_result_during_exit();
        }
    }

    /// Compile a return statement.
    ///
    /// This helper injects all necessary finalisers at the return site before
    /// performing the final return. If user-defined finally-blocks are
    /// present in the finaliser stack, the method instead jumps to a
    /// finally-block that ends with a return.
    pub(super) fn compile_return(&mut self, has_param: bool) {
        if self.is_async_generator() && has_param {
            // AsyncGenerators perform an Await before wrapping the result in a
            // ReturnCompletion and returning it.
            // Because this happens before the ReturnCompletion wrapping, it
            // means that the Await instruction should be injected before the
            // finalisers run.
            self.add_instruction(Instruction::Await);
        }
        let (stack_contains_finally_blocks, stack_contains_finalisers) = self
            .control_flow_stack
            .iter()
            .fold((false, false), |acc, entry| {
                (
                    acc.0 || entry.is_return_target(),
                    acc.1 || entry.requires_return_finalisation(false),
                )
            });
        if !stack_contains_finalisers {
            // If there are no finalisers to be called, then we can just jump
            // straight to Return. This is the common case.
            self.add_instruction(Instruction::Return);
            return;
        } else if !stack_contains_finally_blocks {
            // If there are no finally-blocks to be visited, then we can just
            // directly inline all the finalisers at the return site. Note that
            // we can skip exiting declarative environments but must exit catch
            // blocks so as to ensure they don't interfere with closing of
            // iterators.
            for entry in self.control_flow_stack.iter().rev() {
                if entry.requires_return_finalisation(true) {
                    // Note: return always sets a value to the result register.
                    entry.compile_exit(&mut self.executable, true);
                }
            }
            self.add_instruction(Instruction::Return);
            return;
        }
        // The rare case: We have at least one finally-block in the stack. In
        // this case we have to perform normal unwinding of the stack until the
        // first finally-block.
        for entry in self.control_flow_stack.iter_mut().rev() {
            if entry.is_return_target() {
                let return_source = self
                    .executable
                    .add_instruction_with_jump_slot(Instruction::Jump);
                entry.add_return_source(return_source);
                return;
            }
            // Note: return always sets a value to the result register.
            entry.compile_exit(&mut self.executable, true);
        }
        unreachable!()
    }

    /// Returns true if the current instruction pointer is unreachable.
    pub(crate) fn is_unreachable(&self) -> bool {
        self.executable.is_unreachable()
    }

    /// Compile a function body into the current context.
    ///
    /// This is useful when the function body is part of a larger whole, namely
    /// with class constructors.
    pub(crate) fn set_call_environment(&mut self, call_environment: CallEnvironment) {
        self.executable.set_call_environment(call_environment);
    }

    /// Says that the function being compiled keeps its parameters in its
    /// first `count` stack slots, filled by whoever starts its code.
    pub(super) fn set_stack_parameters(&mut self, count: u16) {
        self.executable.set_stack_parameters(count);
    }

    /// How many values the code compiled so far leaves on the stack here.
    pub(super) fn stack_depth(&self) -> usize {
        self.executable.stack_depth()
    }

    /// Returns the environment a \[\[Call]] of the function needs (see
    /// function_declaration_instantiation::instantiation).
    pub(crate) fn compile_function_body(
        &mut self,
        data: CompileFunctionBodyData<'script, '_>,
    ) -> CallEnvironment {
        if self.executable.agent.options.print_internals {
            eprintln!();
            eprintln!("=== Compiling Function ===");
            eprintln!();
        }

        // A concise arrow body is an expression statement whose value the
        // implicit return reads.
        self.discard_completion = !data.ast.is_concise_body();
        let mut stack_variables =
            Vec::with_capacity(data.ast.formal_parameters().parameters_count());

        let call_environment = function_declaration_instantiation::instantiation(
            self,
            &mut stack_variables,
            data.ast,
            data.is_strict,
            data.is_lexical,
        );

        if self.is_generator() {
            // Perform a Yield after FunctionDeclarationInstantiation; this is
            // when the Generator object actually gets created.
            self.add_instruction_with_constant(Instruction::StoreConstant, Value::Undefined);
            self.add_instruction(Instruction::Yield);
        }

        // The variables of enclosing functions that the function reads in
        // its loops and that have one value for as long as a call of it
        // lasts: each has a stack slot that keeps the value once it was
        // read.
        for symbol in kept_captures(self, data.ast) {
            let kept = self.push_kept_capture(symbol);
            stack_variables.push(kept);
        }

        let body: &'script [Statement<'script>] = data.ast.ecmascript_code().statements.as_slice();

        self.compile_statements(body);

        for stack_variable in stack_variables {
            stack_variable.exit(self);
        }
        call_environment
    }

    /// A directive is an ExpressionStatement of a string literal: the value
    /// of a Script or eval code that ends in its directive prologue is the
    /// last directive's string.
    pub(crate) fn compile_directive_prologue(
        &mut self,
        directives: &'script [ast::Directive<'script>],
    ) {
        if let Some(directive) = directives.last() {
            let (agent, gc) = self.get_agent_and_gc();
            let value = string_literal_to_wtf8(agent, &directive.expression, gc);
            self.add_instruction_with_constant(Instruction::StoreConstant, value);
        }
    }

    pub(crate) fn compile_statements(&mut self, body: &'script [Statement<'script>]) {
        let iter = body.iter();

        for stmt in iter {
            let result = stmt.compile(self);
            if result.is_break() {
                break;
            }
        }
    }

    pub(crate) fn do_implicit_return(&mut self) {
        if !self.is_unreachable() {
            if self.is_async_generator() {
                self.add_instruction(Instruction::Await);
            }
            self.add_instruction(Instruction::Return);
        }
    }

    pub(crate) fn finish(self) -> Executable<'gc> {
        if let Some(message) = self.unsupported {
            return self.executable.finish_as_unsupported_stub(message);
        }
        debug_assert!(
            self.control_flow_stack.is_empty(),
            "Control flow stack contained: {:?}",
            self.control_flow_stack
        );
        self.executable.finish()
    }

    pub(super) fn add_instruction(&mut self, instruction: Instruction) {
        self.executable.add_instruction(instruction);
    }

    /// The function of a method call, just loaded for the call, is pushed
    /// after its this value instead of with a Reference: see
    /// [`ExecutableContext::keep_this_under_function`]. Returns the this
    /// value's place on the stack, which the call takes with the function,
    /// where that was done.
    pub(super) fn keep_this_under_function(&mut self) -> Option<StackValue> {
        if self.executable.keep_this_under_function() {
            Some(self.mark_stack_value())
        } else {
            None
        }
    }

    /// Makes `jump` go to `target`, a place the code has already passed.
    pub(super) fn set_jump_target(&mut self, jump: JumpIndex, target: JumpIndex) {
        self.executable.set_jump_target(jump, target);
    }

    /// The case `case` of the switch table `table` starts here.
    pub(super) fn set_switch_target_here(&mut self, table: usize, case: usize) {
        self.executable.set_switch_target_here(table, case);
    }

    pub(super) fn add_instruction_with_jump_slot(&mut self, instruction: Instruction) -> JumpIndex {
        self.executable.add_instruction_with_jump_slot(instruction)
    }

    pub(super) fn add_jump_instruction_to_index(
        &mut self,
        instruction: Instruction,
        jump_index: JumpIndex,
    ) {
        self.executable
            .add_jump_instruction_to_index(instruction, jump_index);
    }

    pub(super) fn get_jump_index_to_here(&mut self) -> JumpIndex {
        self.executable.get_jump_index_to_here()
    }

    pub(super) fn add_instruction_with_immediate(
        &mut self,
        instruction: Instruction,
        immediate: usize,
    ) {
        self.executable
            .add_instruction_with_immediate(instruction, immediate);
    }

    pub(super) fn add_instruction_with_constant(
        &mut self,
        instruction: Instruction,
        constant: impl Into<Value<'gc>>,
    ) {
        self.executable
            .add_instruction_with_constant(instruction, constant);
    }

    pub(super) fn add_instruction_with_identifier(
        &mut self,
        instruction: Instruction,
        identifier: PropertyKey<'gc>,
    ) {
        self.executable
            .add_instruction_with_identifier(instruction, identifier);
    }

    pub(super) fn new_binding_site(&mut self) -> Option<IndexType> {
        self.executable.new_binding_site()
    }

    pub(super) fn add_instruction_with_identifier_and_site(
        &mut self,
        instruction: Instruction,
        identifier: PropertyKey<'gc>,
        site: IndexType,
    ) {
        self.executable
            .add_instruction_with_identifier_and_site(instruction, identifier, site);
    }

    pub(super) fn add_instruction_with_identifier_site_and_slot(
        &mut self,
        instruction: Instruction,
        identifier: PropertyKey<'gc>,
        site: IndexType,
        slot: IndexType,
    ) {
        self.executable
            .add_instruction_with_identifier_site_and_slot(instruction, identifier, site, slot);
    }

    pub(super) fn add_instruction_with_cache(
        &mut self,
        instruction: Instruction,
        cache: PropertyLookupCache<'gc>,
    ) {
        self.executable
            .add_instruction_with_cache(instruction, cache);
    }

    pub(super) fn add_operator_on_local(&mut self, slot: usize, operator: Instruction) {
        self.executable.add_operator_on_local(slot, operator);
    }

    pub(super) fn add_instruction_with_identifier_cache_and_slot(
        &mut self,
        instruction: Instruction,
        identifier: String<'gc>,
        cache: PropertyLookupCache<'gc>,
        slot: usize,
    ) {
        self.executable
            .add_instruction_with_identifier_cache_and_slot(
                instruction,
                identifier.to_property_key(),
                cache,
                slot,
            );
    }

    pub(super) fn add_instruction_with_cache_and_immediate(
        &mut self,
        instruction: Instruction,
        cache: PropertyLookupCache<'gc>,
        immediate: usize,
    ) {
        self.executable
            .add_instruction_with_cache_and_immediate(instruction, cache, immediate);
    }

    pub(super) fn add_instruction_with_identifier_and_cache(
        &mut self,
        instruction: Instruction,
        identifier: String<'gc>,
        cache: PropertyLookupCache<'gc>,
    ) {
        self.executable.add_instruction_with_identifier_and_cache(
            instruction,
            identifier.to_property_key(),
            cache,
        );
    }

    pub(super) fn add_instruction_with_identifier_and_constant(
        &mut self,
        instruction: Instruction,
        identifier: String<'gc>,
        constant: impl Into<Value<'gc>>,
    ) {
        self.executable
            .add_instruction_with_identifier_and_constant(
                instruction,
                identifier.to_property_key(),
                constant,
            );
    }

    pub(super) fn add_instruction_with_identifier_and_immediate(
        &mut self,
        instruction: Instruction,
        identifier: String<'gc>,
        immediate: usize,
    ) {
        self.executable
            .add_instruction_with_identifier_and_immediate(
                instruction,
                identifier.to_property_key(),
                immediate,
            );
    }

    pub(super) fn add_instruction_with_immediate_and_immediate(
        &mut self,
        instruction: Instruction,
        immediate1: usize,
        immediate2: usize,
    ) {
        self.executable
            .add_instruction_with_immediate_and_immediate(instruction, immediate1, immediate2);
    }

    pub(super) fn add_instruction_with_immediate_and_constant(
        &mut self,
        instruction: Instruction,
        immediate: usize,
        constant: impl Into<Value<'gc>>,
    ) {
        self.executable.add_instruction_with_immediate_and_constant(
            instruction,
            immediate,
            constant.into(),
        );
    }

    pub(super) fn add_instruction_with_function_expression(
        &mut self,
        instruction: Instruction,
        function_expression: FunctionExpression<'gc>,
    ) {
        self.executable
            .add_instruction_with_function_expression(instruction, function_expression);
    }

    /// Add an Instruction that takes a function expression and an immediate
    /// as its bytecode parameters.
    ///
    /// Returns the function expression's index.
    pub(super) fn add_instruction_with_function_expression_and_immediate(
        &mut self,
        instruction: Instruction,
        function_expression: FunctionExpression<'gc>,
        immediate: usize,
    ) -> usize {
        self.executable
            .add_instruction_with_function_expression_and_immediate(
                instruction,
                function_expression,
                immediate,
            )
    }

    pub(super) fn add_instruction_with_shape(
        &mut self,
        instruction: Instruction,
        shape: ObjectShape<'gc>,
    ) {
        self.executable
            .add_instruction_with_shape(instruction, shape);
    }

    pub(super) fn add_arrow_function_expression(
        &mut self,
        arrow_function_expression: ArrowFunctionExpression<'gc>,
    ) {
        self.executable
            .add_arrow_function_expression(arrow_function_expression);
    }

    pub(super) fn set_jump_target_here(&mut self, jump: JumpIndex) {
        self.executable.set_jump_target_here(jump);
    }

    /// Whether a member expression names the property `identifier` by a
    /// 16-bit operand: code with tens of thousands of distinct property names
    /// names the rest by a wide constant key.
    pub(super) fn property_name_fits(&self, identifier: PropertyKey<'gc>) -> bool {
        self.executable.property_name_fits(identifier)
    }

    pub(super) fn add_instruction_with_next_class_initializer_index(
        &mut self,
        instruction: Instruction,
    ) {
        self.executable
            .add_instruction_with_next_class_initializer_index(instruction);
    }

    pub(super) fn set_function_expression_bytecode(
        &mut self,
        index: usize,
        executable: Executable<'gc>,
    ) {
        self.executable
            .set_function_expression_bytecode(index, executable);
    }

    pub(super) fn add_class_initializer_bytecode(
        &mut self,
        executable: Executable<'gc>,
        has_constructor_parent: bool,
    ) {
        self.executable
            .add_class_initializer_bytecode(executable, has_constructor_parent);
    }

    pub(super) fn set_instance_initializer(&mut self, executable: Executable<'gc>) {
        self.executable.set_instance_initializer(executable);
    }

    pub(super) fn add_class_initializer(&mut self, has_constructor_parent: bool) {
        self.executable
            .add_class_initializer(has_constructor_parent);
    }
}

#[cfg(debug_assertions)]
trait Undroppable {
    #[inline(always)]
    fn on_drop() {
        // In debug builds only, check if we're being dropped because of
        // unwinding and if not, panic. We do not want to generate any panics in
        // release builds because this is mostly a development time aid, not a
        // runtime safety guarantee.
        #[cfg(debug_assertions)]
        if !std::thread::panicking() {
            panic!(
                "Unhandled {}: this type should be explicitly consumed, not dropped",
                core::any::type_name::<Self>()
            );
        }
    }
}

#[must_use]
pub(crate) struct LexicalScope;
#[cfg(debug_assertions)]
impl Undroppable for LexicalScope {}

impl LexicalScope {
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) {
        ctx.exit_lexical_scope(self);
    }
}

#[cfg(debug_assertions)]
impl Drop for LexicalScope {
    fn drop(&mut self) {
        Self::on_drop();
    }
}

#[must_use]
pub(crate) struct ClassStaticBlock;
#[cfg(debug_assertions)]
impl Undroppable for ClassStaticBlock {}

impl ClassStaticBlock {
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) {
        ctx.exit_class_static_block(self);
    }
}

#[cfg(debug_assertions)]
impl Drop for ClassStaticBlock {
    fn drop(&mut self) {
        Self::on_drop();
    }
}

/// A Value was pushed onto the VM stack. The Value must be popped from the
/// stack under all possible execution paths.
pub(crate) struct StackValue;
#[cfg(debug_assertions)]
impl Undroppable for StackValue {}

impl StackValue {
    /// Store a StackValue as the result value.
    pub(crate) fn store(self, ctx: &mut CompileContext) {
        ctx.pop_stack_value(self);
        if ctx.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        ctx.executable.add_instruction(Instruction::Store);
    }

    /// Pop a StackValue from the stack.
    pub(crate) fn pop(self, ctx: &mut CompileContext) {
        ctx.pop_stack_value(self);
        if ctx.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        ctx.executable.add_instruction(Instruction::PopStack);
    }

    /// Remove a StackValue from the stack using UpdateEmpty.
    pub(crate) fn update_empty(self, ctx: &mut CompileContext) {
        ctx.pop_stack_value(self);
        if ctx.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        ctx.executable.add_instruction(Instruction::UpdateEmpty);
    }

    /// Forget a StackValue. This should be used when an instruction consumes
    /// from the stack or when a StackValue becomes lost on the stack due to a
    /// bytecode branch becoming unreachable (eg. by a Throw instruction). In
    /// unreachable cases a try-catch block should eventually drop the Value
    /// from the stack automatically.
    pub(crate) fn forget(self, ctx: &mut CompileContext) {
        ctx.pop_stack_value(self);
    }
}

#[cfg(debug_assertions)]
impl Drop for StackValue {
    fn drop(&mut self) {
        Self::on_drop();
    }
}

pub(crate) struct StackVariable;
#[cfg(debug_assertions)]
impl Undroppable for StackVariable {}

impl StackVariable {
    /// Pop a StackVariable from the stack.
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) {
        ctx.pop_stack_variable(self);
    }
}

#[cfg(debug_assertions)]
impl Drop for StackVariable {
    fn drop(&mut self) {
        Self::on_drop();
    }
}

pub(crate) struct StackResultValue {
    stack_slot: u32,
}
#[cfg(debug_assertions)]
impl Undroppable for StackResultValue {}

impl StackResultValue {
    /// Read the StackResultValue value into the result register.
    pub(crate) fn read(&self, ctx: &mut CompileContext) {
        ctx.add_instruction_with_immediate(
            Instruction::GetValueFromIndex,
            self.stack_slot as usize,
        );
    }

    /// Write a value into the StackResultValue stack slot.
    pub(crate) fn write(&self, ctx: &mut CompileContext) {
        ctx.add_instruction_with_immediate(Instruction::PutValueToIndex, self.stack_slot as usize);
    }

    /// Test the value in the stack slot against the `selectors` of a
    /// `switch` statement's cases, in source order, by one instruction that
    /// jumps to the first case it is strictly equal to. Returns the switch
    /// table, whose cases say where they start with
    /// [`CompileContext::set_switch_target_here`]; None, with nothing added,
    /// if the executable has no room for it.
    pub(crate) fn jump_to_case<'gc>(
        &self,
        ctx: &mut CompileContext<'_, '_, 'gc, '_>,
        selectors: &[Value<'gc>],
    ) -> Option<usize> {
        ctx.executable
            .add_switch_table(self.stack_slot as usize, selectors)
    }

    /// UpdateEmpty an StackResultValue from the stack into the result register.
    #[inline(always)]
    pub(crate) fn update_empty(self, ctx: &mut CompileContext) {
        ctx.pop_stack_result_value(self);
        if ctx.is_unreachable() {
            // OPTIMISATION: We don't need to add exit handling if this line is
            // unreachable.
            return;
        }
        ctx.executable.add_instruction(Instruction::UpdateEmpty);
    }

    /// Forget an StackResultValue. This is useful when someone else takes care of popping the stack.
    #[inline(always)]
    pub(crate) fn forget(self, ctx: &mut CompileContext) {
        ctx.pop_stack_result_value(self);
    }
}

#[cfg(debug_assertions)]
impl Drop for StackResultValue {
    fn drop(&mut self) {
        Self::on_drop();
    }
}

pub(crate) enum BlockEnvPrep {
    Var(StackVariable),
    Env(LexicalScope),
}

impl BlockEnvPrep {
    #[inline(always)]
    pub(crate) fn is_env(&self) -> bool {
        matches!(self, BlockEnvPrep::Env(_))
    }

    /// Pop a BlockEnvPrep from the stack.
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) {
        match self {
            BlockEnvPrep::Var(var) => var.exit(ctx),
            BlockEnvPrep::Env(scope) => scope.exit(ctx),
        }
    }
}

pub(crate) struct PrivateScope;
#[cfg(debug_assertions)]
impl Undroppable for PrivateScope {}

impl PrivateScope {
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) {
        ctx.exit_private_scope(self);
    }
}

#[cfg(debug_assertions)]
impl Drop for PrivateScope {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) struct TryCatchBlock(JumpIndex);
#[cfg(debug_assertions)]
impl Undroppable for TryCatchBlock {}

impl TryCatchBlock {
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) -> JumpIndex {
        let throw_handler = self.0.clone();
        ctx.exit_try_catch_block(self);
        throw_handler
    }
}

#[cfg(debug_assertions)]
impl Drop for TryCatchBlock {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) struct TryFinallyBlock;
#[cfg(debug_assertions)]
impl Undroppable for TryFinallyBlock {}

impl TryFinallyBlock {
    #[inline(always)]
    pub(crate) fn exit<'s>(
        self,
        ctx: &mut CompileContext<'_, 's, '_, '_>,
        block: &'s ast::BlockStatement<'s>,
        jump_over_catch_blocks: Option<JumpIndex>,
    ) {
        ctx.exit_try_finally_block(self, block, jump_over_catch_blocks);
    }
}

#[cfg(debug_assertions)]
impl Drop for TryFinallyBlock {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) struct IfStatement;
#[cfg(debug_assertions)]
impl Undroppable for IfStatement {}

impl IfStatement {
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext, has_result: bool) {
        ctx.exit_if_statement(self, has_result);
    }
}

#[cfg(debug_assertions)]
impl Drop for IfStatement {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) struct LabelledStatement;
#[cfg(debug_assertions)]
impl Undroppable for LabelledStatement {}

impl LabelledStatement {
    /// Returns true if a break targets the label.
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) -> bool {
        ctx.exit_label(self)
    }
}

#[cfg(debug_assertions)]
impl Drop for LabelledStatement {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) struct FinallyBlock;
#[cfg(debug_assertions)]
impl Undroppable for FinallyBlock {}

impl FinallyBlock {
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) {
        core::mem::forget(self);
        ctx.exit_finally_block();
    }
}

#[cfg(debug_assertions)]
impl Drop for FinallyBlock {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) enum Loop {
    Enumerator(JumpIndex),
    SyncIterator(JumpIndex),
    AsyncIterator(JumpIndex),
}
#[cfg(debug_assertions)]
impl Undroppable for Loop {}

impl Loop {
    #[inline(always)]
    pub(crate) fn on_abrupt_exit(&self) -> JumpIndex {
        match self {
            Self::Enumerator(t) | Self::SyncIterator(t) | Self::AsyncIterator(t) => t.clone(),
        }
    }

    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext, continue_target: JumpIndex) {
        match self {
            Self::Enumerator(_) => {
                core::mem::forget(self);
                ctx.exit_loop(continue_target)
            }
            Self::SyncIterator(_) => {
                core::mem::forget(self);
                ctx.exit_iterator(continue_target)
            }
            Self::AsyncIterator(_) => {
                core::mem::forget(self);
                ctx.exit_async_iterator(continue_target)
            }
        }
    }
}

#[cfg(debug_assertions)]
impl Drop for Loop {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) struct SwitchBlock;
#[cfg(debug_assertions)]
impl Undroppable for SwitchBlock {}

impl SwitchBlock {
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) {
        ctx.exit_switch(self);
    }
}

#[cfg(debug_assertions)]
impl Drop for SwitchBlock {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) struct IteratorStackEntry(JumpIndex);
#[cfg(debug_assertions)]
impl Undroppable for IteratorStackEntry {}

impl IteratorStackEntry {
    #[inline(always)]
    pub(crate) fn on_abrupt_exit(&self) -> JumpIndex {
        self.0.clone()
    }

    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) -> JumpIndex {
        let throw_handler = self.0.clone();
        ctx.pop_iterator_stack(self);
        throw_handler
    }
}

#[cfg(debug_assertions)]
impl Drop for IteratorStackEntry {
    fn drop(&mut self) {
        Self::on_drop();
    }
}
pub(crate) struct ArrayDestructuring(JumpIndex);
#[cfg(debug_assertions)]
impl Undroppable for ArrayDestructuring {}

impl ArrayDestructuring {
    #[inline(always)]
    pub(crate) fn exit(self, ctx: &mut CompileContext) -> JumpIndex {
        let throw_handler = self.0.clone();
        ctx.exit_array_destructuring(self);
        throw_handler
    }
}

#[cfg(debug_assertions)]
impl Drop for ArrayDestructuring {
    fn drop(&mut self) {
        Self::on_drop();
    }
}

pub(crate) trait CompileEvaluation<'a, 's, 'gc, 'scope> {
    type Output;

    fn compile(&'s self, ctx: &mut CompileContext<'a, 's, 'gc, 'scope>) -> Self::Output;
}

pub(crate) trait CompileLabelledEvaluation<'a, 's, 'gc, 'scope> {
    type Output;

    fn compile_labelled(
        &'s self,
        label_set: Option<&mut Vec<&'s LabelIdentifier<'s>>>,
        ctx: &mut CompileContext<'a, 's, 'gc, 'scope>,
    ) -> Self::Output;
}

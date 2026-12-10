export interface SemanticPurposeGuidance {
  purposeKey: string;
  title: string;
  purposeDescription: string;
  usuallyInclude: string[];
  avoid: string[];
  typicalCitationUse: string;
  faintHelperText: string;
  suggestionChips: string[];
}

export const SEMANTIC_PURPOSE_GUIDANCE_MAP: Record<string, SemanticPurposeGuidance> = {
  BACKGROUND: {
    purposeKey: 'BACKGROUND',
    title: 'Background to the Study',
    purposeDescription: 'Introduce the broader subject and progressively narrow the discussion toward the specific project or study.',
    usuallyInclude: [
      'broader domain context',
      'important scholarly evidence',
      'local/contextual situation',
      'relevant problems or developments',
      'transition toward the proposed study/project',
    ],
    avoid: [
      'repeating the Problem Statement',
      'turning the section into the full Literature Review',
      'unsupported statistics',
      'claiming proposed work has already been completed',
    ],
    typicalCitationUse: 'Moderate to high.',
    faintHelperText: 'Move from the broader subject to the specific study/project context. Use relevant evidence, explain the local context and gradually introduce the motivation for the project.',
    suggestionChips: ['Keep concise', 'Focus on local context', 'Use strongest evidence', 'Avoid repeating Problem Statement'],
  },
  PROBLEM_STATEMENT: {
    purposeKey: 'PROBLEM_STATEMENT',
    title: 'Statement of the Problem',
    purposeDescription: 'Describe the specific problem, affected stakeholders, present situation, desired situation, and the project\'s proposed response.',
    usuallyInclude: [
      'clear definition of the core gap/issue',
      'negative impacts or consequences on stakeholders',
      'evidence of problem severity',
      'justification for project intervention',
    ],
    avoid: [
      'vague or overly broad statements',
      'jumping directly to solution without establishing problem',
      'unverified assertions',
    ],
    typicalCitationUse: 'Moderate.',
    faintHelperText: 'Describe the specific problem, affected stakeholders, present situation, desired situation and the project\'s proposed response.',
    suggestionChips: ['Highlight core pain point', 'Quantify impact', 'Identify stakeholders', 'Avoid premature solution'],
  },
  LITERATURE_REVIEW: {
    purposeKey: 'LITERATURE_REVIEW',
    title: 'Literature Review',
    purposeDescription: 'Synthesize relevant sources by themes, agreements, differences, methods and gaps rather than summarising one paper at a time.',
    usuallyInclude: [
      'thematic categorization of scholarly work',
      'critical evaluation of existing methods',
      'identification of consensus and conflict',
      'clear link to research questions and gaps',
    ],
    avoid: [
      'paper-by-paper summaries ("Author A said X, Author B said Y")',
      'irrelevancies unlinked to study scope',
      'unsupported generalizations',
    ],
    typicalCitationUse: 'High.',
    faintHelperText: 'Synthesize relevant sources by themes, agreements, differences, methods and gaps rather than summarising one paper at a time.',
    suggestionChips: ['Group by themes', 'Highlight methodological gaps', 'Synthesize conflicting findings', 'Compare key approaches'],
  },
  RESEARCH_GAP: {
    purposeKey: 'RESEARCH_GAP',
    title: 'Research Gap / Need for Study',
    purposeDescription: 'Articulate the exact void, limitation, or unaddressed opportunity in current literature or engineering solutions.',
    usuallyInclude: [
      'specific boundary of current knowledge/solutions',
      'why existing approaches fall short',
      'how this study directly addresses the gap',
    ],
    avoid: [
      'asserting universal absence without search evidence',
      'exaggerating significance',
    ],
    typicalCitationUse: 'Moderate to high.',
    faintHelperText: 'Identify the specific limitation, unaddressed gap, or missing methodology in prior work that this project addresses.',
    suggestionChips: ['Highlight specific void', 'Reference key limitations', 'Link to project objectives'],
  },
  SIGNIFICANCE: {
    purposeKey: 'SIGNIFICANCE',
    title: 'Significance & Justification of Study',
    purposeDescription: 'Explain why the proposed study or engineering solution matters, its practical/academic impact, and expected benefits for stakeholders.',
    usuallyInclude: [
      'value proposition for direct stakeholders and end-users',
      'contributions to scientific knowledge or practical engineering',
      'justification for resources and research effort',
    ],
    avoid: [
      'overstating claims beyond project scope',
      'confusing significance with implementation details',
    ],
    typicalCitationUse: 'Moderate.',
    faintHelperText: 'Explain the importance, practical relevance, academic contributions, and real-world benefits of this study.',
    suggestionChips: ['Highlight user impact', 'Emphasize novelty', 'Justify project need', 'Specify beneficiary groups'],
  },
  JUSTIFICATION: {
    purposeKey: 'JUSTIFICATION',
    title: 'Justification & Rationale',
    purposeDescription: 'Provide a strong rationale explaining the necessity of undertaking this research or software project.',
    usuallyInclude: [
      'underlying motivation and strategic necessity',
      'alignment with organizational, regional, or industry priorities',
      'rationale for chosen approach',
    ],
    avoid: [
      'unsupported personal opinions',
      'vague generalizations',
    ],
    typicalCitationUse: 'Moderate.',
    faintHelperText: 'Articulate the rationale and compelling justification for undertaking this research or engineering design.',
    suggestionChips: ['Provide clear rationale', 'Link to industry needs', 'Highlight urgency'],
  },
  METHODOLOGY: {
    purposeKey: 'METHODOLOGY',
    title: 'Methodology & Research Design',
    purposeDescription: 'Explain the research design, data collection methods, population/sample, tools, and step-by-step procedures used to achieve the objectives.',
    usuallyInclude: [
      'research paradigm or engineering framework',
      'data collection and analysis instruments',
      'sampling procedures or system input preparation',
      'step-by-step workflow description',
    ],
    avoid: [
      'generic textbook definitions without project application',
      'leaving out technical tools or implementation frameworks',
    ],
    typicalCitationUse: 'Moderate.',
    faintHelperText: 'Explain the research design, data collection methods, population/sample, tools, and step-by-step procedures used to achieve the objectives.',
    suggestionChips: ['Specify tools & libraries', 'Explain step-by-step flow', 'Justify design choices', 'Describe data collection'],
  },
  SYSTEM_DESIGN: {
    purposeKey: 'SYSTEM_DESIGN',
    title: 'System Architecture & Design',
    purposeDescription: 'Detail the system architecture, component breakdown, data models, workflow diagrams, and technical decisions.',
    usuallyInclude: [
      'high-level architectural pattern (MVC, Microservices, etc.)',
      'component interface definitions',
      'data schema and entity relationships',
      'security and scalability considerations',
    ],
    avoid: [
      'unsupported architectural claims',
      'omitting key system boundaries',
    ],
    typicalCitationUse: 'Low to moderate.',
    faintHelperText: 'Detail the system architecture, component breakdown, database schema, workflow diagrams, and design decisions.',
    suggestionChips: ['Include architecture diagram', 'Detail data schema', 'Specify API contracts', 'Highlight security constraints'],
  },
  IMPLEMENTATION: {
    purposeKey: 'IMPLEMENTATION',
    title: 'Implementation & Construction',
    purposeDescription: 'Describe the concrete software engineering, code structures, algorithms, and key module implementations.',
    usuallyInclude: [
      'core algorithms and execution flow',
      'integration points and third-party APIs',
      'key code structures and optimization strategies',
    ],
    avoid: [
      'dumping long raw code listings without narrative explanation',
      'claiming completion without implementation records',
    ],
    typicalCitationUse: 'Low.',
    faintHelperText: 'Describe core algorithms, software components, integration patterns, and code structure built for the project.',
    suggestionChips: ['Highlight key algorithms', 'Include code snippets', 'Explain API integrations'],
  },
  TESTING: {
    purposeKey: 'TESTING',
    title: 'Testing & Evaluation Strategy',
    purposeDescription: 'Present testing strategies, test cases, automated unit/integration test results, performance metrics, and evaluation outcomes.',
    usuallyInclude: [
      'testing methodology (unit, integration, user acceptance)',
      'test execution matrix and pass/fail criteria',
      'performance benchmarks and metric comparisons',
    ],
    avoid: [
      'reporting test results in proposals before execution',
      'vague testing claims without quantitative metrics',
    ],
    typicalCitationUse: 'Low to moderate.',
    faintHelperText: 'Present testing strategies, test cases, automated unit/integration test results, performance metrics, and evaluation outcomes.',
    suggestionChips: ['Summarize test cases', 'Include performance metrics', 'Detail coverage stats', 'Compare expected vs actual'],
  },
  RESULTS: {
    purposeKey: 'RESULTS',
    title: 'Results & Findings',
    purposeDescription: 'Present findings objectively using narrative explanations, tables, and figures corresponding directly to the research questions.',
    usuallyInclude: [
      'objective data presentation',
      'tables and charts for key metrics',
      'direct mapping to research objectives',
    ],
    avoid: [
      'speculative interpretation in the results section',
      'unlabeled data tables or charts',
    ],
    typicalCitationUse: 'Low.',
    faintHelperText: 'Present findings objectively using narrative explanations, tables, and figures corresponding directly to the research questions.',
    suggestionChips: ['Present key metrics', 'Use summary tables', 'Highlight objective fulfillment', 'Compare baseline results'],
  },
  CONCLUSION: {
    purposeKey: 'CONCLUSION',
    title: 'Conclusion & Future Work',
    purposeDescription: 'Summarize main findings, restate fulfillment of objectives, highlight key contributions, and acknowledge study limitations.',
    usuallyInclude: [
      'summary of core findings',
      'fulfillment of project aim and objectives',
      'practical/academic contributions',
      'limitations and recommendations for future research',
    ],
    avoid: [
      'introducing brand new unstudied topics',
      'overstating study conclusions',
    ],
    typicalCitationUse: 'Low.',
    faintHelperText: 'Summarize main findings, restate fulfillment of objectives, highlight key contributions, and acknowledge study limitations.',
    suggestionChips: ['Restate objective achievement', 'Highlight key contributions', 'Acknowledge study limitations'],
  },
};

export function getSemanticPurposeGuidance(purpose?: string): SemanticPurposeGuidance {
  const aliases: Record<string,string> = {FINDINGS:'RESULTS',CONCLUSIONS:'CONCLUSION',POPULATION_SAMPLING:'METHODOLOGY',DATA_COLLECTION_METHOD:'METHODOLOGY',RESEARCH_INSTRUMENT:'METHODOLOGY'};
  const raw = (purpose || '').toUpperCase().trim();
  const key = aliases[raw] ?? raw;
  if (key && SEMANTIC_PURPOSE_GUIDANCE_MAP[key]) {
    return SEMANTIC_PURPOSE_GUIDANCE_MAP[key];
  }
  if(key==='OBJECTIVES')return {
    purposeKey:key,title:'Objectives',purposeDescription:'State approved project objectives.',usuallyInclude:[],avoid:[],typicalCitationUse:'Normally none.',
    faintHelperText:'State the core aim and specific objectives in clear project voice, aligned with the approved problem and scope.',
    suggestionChips:['Align objectives with the approved problem.','Use measurable active verbs.'],
  };
  return {
    purposeKey: key || 'GENERAL', title: 'Section guidance', purposeDescription: 'Follow the selected section and template requirements.',
    usuallyInclude: [], avoid: ['Unsupported claims'], typicalCitationUse: 'Contextual.',
    faintHelperText: 'Follow the selected section and template requirements using supplied project facts and relevant evidence.',
    suggestionChips: ['Keep this section concise.', 'Use scholarly tone.', 'Avoid repetition.'],
  };
}

export function getDocumentTypeExplanation(docType?: string): { title: string; explanation: string } {
  const type = (docType || '').toUpperCase();
  if (type.includes('PROPOSAL')) {
    return {
      title: 'Project Proposal',
      explanation:
        'This document describes proposed/planned work. Implementation, testing, results and evaluation should not be written as completed unless verified preliminary evidence exists.',
    };
  }
  if (type.includes('DISSERTATION') || type.includes('THESIS') || type.includes('FINAL')) {
    return {
      title: 'Final Report / Thesis',
      explanation:
        'This document presents a completed study or engineering project. Methodology, implementation, and evaluation must be supported by actual verified execution records and data.',
    };
  }
  if (type.includes('COURSEWORK')) {
    return {
      title: 'Coursework / Assignment',
      explanation:
        'This document follows assignment-specific guidelines. Evidence and structure should align with stated rubric expectations.',
    };
  }
  return {
    title: docType ? docType.replaceAll('_', ' ') : 'Academic Document',
    explanation:
      'This document is drafted following universal academic rigor, evidence traceability, and research design alignment.',
  };
}

export function getGenerationPolicyExplanation(policy?: string): { title: string; explanation: string } {
  const p = (policy || '').toUpperCase();
  if (p === 'PROJECT_DERIVED_AI') {
    return {
      title: 'Project Derived AI Policy',
      explanation:
        'This section is mainly generated from approved project information, Project Brief facts and relevant document context. External literature may support external factual claims, but the system should not force citations onto project decisions.',
    };
  }
  if (p === 'CONTEXTUAL_AI') {
    return {
      title: 'Contextual AI Policy',
      explanation:
        'This section synthesizes internal project decisions with contextual domain knowledge. Scholarly sources are retrieved to ground background and comparative assertions.',
    };
  }
  if (p === 'SOURCE_GROUNDED_AI') {
    return {
      title: 'Source Grounded AI Policy',
      explanation:
        'This section strictly requires scholarly source grounding. Content generation draws directly from retrieved indexed reference passages.',
    };
  }
  return {
    title: policy ? policy.replaceAll('_', ' ') : 'Standard Policy',
    explanation:
      'Section generation balances internal Project Brief facts with verified indexed scholarly sources.',
  };
}

export function getSourceScopeExplanation(scope: 'ALL_PROJECT_DOCUMENTS' | 'SELECTED_DOCUMENTS' | 'NONE'): { title: string; explanation: string } {
  if (scope === 'ALL_PROJECT_DOCUMENTS') {
    return {
      title: 'All Indexed Project Sources',
      explanation:
        'The AI may search all active indexed scholarly/project sources belonging to this project when evidence is appropriate.',
    };
  }
  if (scope === 'SELECTED_DOCUMENTS') {
    return {
      title: 'Selected Project Sources',
      explanation:
        'The AI searches only the specifically chosen project documents to ground section generation.',
    };
  }
  return {
    title: 'No External Sources',
    explanation:
      'Generation relies exclusively on approved Project Brief definitions and section context without external document retrieval.',
  };
}
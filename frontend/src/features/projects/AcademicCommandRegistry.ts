/** Backend capabilities are the only source of executable command definitions. */
export interface AcademicCommandDefinition {
  command: string; aliases: string[]; label: string; description: string;
  artifactType: string; executionType: string; argumentPolicy: string;
  displayOrder: number; primaryVisible: boolean; available: boolean; executionSupported: boolean;
}
export function getAllCommands(commands: AcademicCommandDefinition[] = []) {
  return commands.filter(c => c.available && c.executionSupported).sort((a,b) => a.displayOrder-b.displayOrder);
}
export function filterCommands(commands: AcademicCommandDefinition[], query: string) {
  const key=query.trim().toLowerCase().replace(/^\//,'');
  return getAllCommands(commands).filter(c => [c.command,c.label,...c.aliases].some(v => v.toLowerCase().includes(key)));
}
export function validateGenerationInstructions(value: string, commands: AcademicCommandDefinition[]): string | undefined {
  const supported=getAllCommands(commands);
  const lines=value.split(/\r?\n/).map(line => line.match(/^\s*\/([a-z]+)(?:\s+(.*))?$/i)).filter(match => match!==null);
  if(lines.length>8)return 'Use at most eight artifact commands in one generation.';
  for(const match of lines) {
    const key=`/${match[1].toLowerCase()}`;
    const definition=supported.find(c => c.command===key || c.aliases.includes(key));
    if(!definition)return `${key} is not available. Choose a command from Quick insert.`;
    if(definition.argumentPolicy==='NUMERIC_DATA_OR_DATASET' && !match[2]?.trim())return 'For a chart, add numeric values (for example Yes=12, No=8) or name an existing project dataset or analysis result.';
  }
}

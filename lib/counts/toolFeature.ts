import type { ToolKey } from '@/lib/notes/toolbarContext';
import type { Feature } from './diary';

const FEATURE_OF: Partial<Record<ToolKey, Feature>> = {
  checklist: 'checklists',
  bulletList: 'lists',
  dashedList: 'lists',
  numberedList: 'lists',
  heading: 'headings',
  heading2: 'headings',
  heading3: 'headings',
  highlight: 'colours',
};

/** Which counted feature a formatting button is, if any. */
export const featureOfTool = (key: ToolKey): Feature | null => FEATURE_OF[key] ?? null;

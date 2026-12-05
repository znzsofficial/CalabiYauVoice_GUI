import type { FileAsset, ResultImage, WikiSearchItem } from './searchApi';

export type ProfileValue = 'default' | 'images' | 'exactFiles' | 'all' | 'advanced' | 'voiceCategory' | 'categoryDownload' | 'voiceSubtitle';
export type Status = 'idle' | 'loading' | 'empty' | 'error' | 'ready';
export type SortValue = 'relevance' | 'last_edit_desc' | 'last_edit_asc' | 'create_timestamp_desc' | 'incoming_links_desc';
export type NamespaceOption = { id: number; name: string };

export type SearchResult = WikiSearchItem & {
  title: string;
  ns: number;
  image?: ResultImage;
  file?: FileAsset;
  categories: string[];
  url: string;
  nsName: string;
  dateStr: string;
  pageSizeKB: string;
  fileSize: string;
  wordCountStr: string;
  delay: string;
};

export type ResultSelection = {
  selected: ReadonlySet<string>;
  disabled: boolean;
  onToggle: (title: string) => void;
};

export type CategoryTree = {
  selection: ResultSelection;
  expanded: ReadonlySet<string>;
  expandedRoots: ReadonlySet<string>;
  keyForTitle: (title: string) => string;
  children: (title: string) => string[] | undefined;
  loading: (title: string) => boolean;
  error: (title: string) => string | undefined;
  onToggleExpanded: (title: string) => void;
  onToggleRootExpanded: (title: string) => void;
  onOpenFiles: (title: string) => void;
  onRetrySubcats: (title: string) => void;
};

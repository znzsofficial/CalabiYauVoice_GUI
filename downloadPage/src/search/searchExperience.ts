import type { ProfileValue } from './searchTypes';

export const SEARCH_TASKS = [
  { profile: 'voiceSubtitle', title: '角色台词与字幕', icon: 'lucide:audio-lines' },
  { profile: 'images', title: '搜图片和音频', icon: 'lucide:images' },
  { profile: 'exactFiles', title: '按文件名下载', icon: 'lucide:list' },
  { profile: 'default', title: '查 Wiki 资料', icon: 'lucide:book-open' }
] as const;

export function searchTask(profile: ProfileValue): typeof SEARCH_TASKS[number]['profile'] {
  if (profile === 'categoryDownload' || profile === 'voiceCategory') return 'images';
  if (profile === 'all' || profile === 'advanced') return 'default';
  return profile;
}

export function initialSearchProfile(params: URLSearchParams): ProfileValue {
  const profile = params.get('mode');
  if (['voiceSubtitle', 'images', 'exactFiles', 'default', 'all', 'advanced', 'voiceCategory', 'categoryDownload'].includes(profile || '')) return profile as ProfileValue;
  // Existing navigation links with ?q= remain Wiki searches, not voice filters.
  return params.get('q')?.trim() ? 'default' : 'voiceSubtitle';
}

const FILE_EXT_PATTERN = /\.(png|jpe?g|webp|gif|svg|mp3|wav|ogg|flac|m4a|mp4|webm)\b/i;
const FILE_PREFIX_PATTERN = /^\s*(?:File|文件|檔案|档案|Image|图像|圖像)\s*[:：]/i;
const MULTI_FILE_SEP_PATTERN = /[\r\n,，、;；]/;

export function looksLikeFileListInput(text: string): boolean {
  const trimmed = text.trim();
  if (!trimmed) return false;
  if (FILE_EXT_PATTERN.test(trimmed) || FILE_PREFIX_PATTERN.test(trimmed)) return true;
  if (MULTI_FILE_SEP_PATTERN.test(trimmed)) {
    const parts = trimmed.split(/[\r\n,，、;；]+/).map(part => part.trim()).filter(Boolean);
    if (parts.length >= 2 && (/[\r\n]/.test(trimmed) || parts.some(part => FILE_EXT_PATTERN.test(part) || FILE_PREFIX_PATTERN.test(part)))) {
      return true;
    }
  }
  return false;
}

export function searchGuide(profile: ProfileValue) {
  if (profile === 'voiceSubtitle') return {
    description: '中、日、英角色台词试听 · 音频与 TXT 字幕下载',
    capabilities: ['WAV 转换', '音频合并', 'TXT 字幕', '别名检索'],
    placeholder: '角色名、昵称或台词关键词…',
    examples: ['星绘', '信', '芙拉薇娅']
  };
  if (profile === 'categoryDownload' || profile === 'voiceCategory') return {
    description: 'Wiki 分类素材 · 批量下载 ZIP',
    capabilities: ['子分类树展开', '文件预览', '含子分类打包 ZIP'],
    placeholder: '搜索分类名…',
    examples: profile === 'voiceCategory' ? ['语音', '星绘'] : ['角色', '武器', '地图', '时装', '语音']
  };
  if (profile === 'exactFiles') return {
    description: '按完整文件名匹配 Wiki 素材 · 批量下载 ZIP',
    capabilities: ['批量校验', 'CDN 直连打包', '自动忽略前缀'],
    placeholder: '',
    examples: []
  };
  if (profile === 'images') return {
    description: '立绘、壁纸、背景音乐及其他 Wiki 附件',
    capabilities: ['在线试听', '大图预览', '跨页多选 ZIP'],
    placeholder: '搜索素材关键词…',
    examples: ['星绘', '壁纸', '香奈美 BGM']
  };
  return {
    description: '角色设定、武器数据、地图与玩法资料',
    capabilities: ['别名联想', '多命名空间', '自定义排序'],
    placeholder: '搜索角色、武器、地图、玩法…',
    examples: ['星绘', '北极星', '空间实验室']
  };
}

export type SearchTourStep = {
  selector: string;
  fallback?: string;
  title: string;
  description: string;
  action?: 'open-character' | 'select-line';
  inCharacter?: boolean;
};

function tourTarget(name: string): string {
  return `[data-search-tour="${name}"]`;
}

const SEARCH_FIELD = tourTarget('query');

export function searchTourSteps(profile: ProfileValue): SearchTourStep[] {
  const steps: SearchTourStep[] = [{
    selector: tourTarget('task'),
    title: '从功能栏开始',
    description: '角色台词和字幕、图片和背景音乐、已知文件名的批量下载，以及 Wiki 资料，都可以直接从这里打开。'
  }];

  if (profile === 'exactFiles') return [...steps, {
    selector: tourTarget('exact-file-names'),
    title: '粘贴文件名清单',
    description: '粘贴带扩展名的完整文件名，支持换行或逗号分隔。文件名本身含逗号时，用英文双引号括起来。'
  }, {
    selector: tourTarget('exact-file-zip'),
    fallback: tourTarget('exact-file-names'),
    title: '核对结果并下载',
    description: '清单会标出找到和未找到的文件。「下载 ZIP」会打包找到的文件。'
  }];

  if (profile === 'voiceSubtitle') return [...steps, {
    selector: SEARCH_FIELD,
    title: '筛选角色或台词',
    description: '输入角色名即可筛选，例如「星绘」。按一句对白找角色时，可以先启用「台词搜索」。'
  }, {
    selector: tourTarget('character'),
    fallback: tourTarget('character-list'),
    title: '打开角色卡片',
    description: '角色详情包含可试听的语音、台词和下载选项。',
    action: 'open-character'
  }, {
    selector: tourTarget('voice-line'),
    fallback: tourTarget('voice-title'),
    title: '试听与勾选',
    description: '每句右侧可试听，左侧方框可选中台词。可以试着勾选这一条，也可以直接继续。',
    action: 'select-line',
    inCharacter: true
  }, {
    selector: tourTarget('voice-download'),
    fallback: tourTarget('voice-title'),
    title: '下载语音和字幕',
    description: '「导出」可设置音频语言和格式，「字幕」可设置 TXT 台词的保存方式。准备好后，可在这里手动下载 ZIP。',
    inCharacter: true
  }];

  const isCategory = profile === 'categoryDownload' || profile === 'voiceCategory';
  steps.push({
    selector: SEARCH_FIELD,
    title: isCategory ? '查找素材分类' : '搜索关键词',
    description: isCategory
      ? '输入分类主题，例如「角色」或「时装」，再点「查找分类」。下方也有快捷搜索。'
      : '输入关键词后点击「搜索」或按回车。「快捷搜索」可直接查看示例结果。'
  });
  if (isCategory) return [...steps, {
    selector: tourTarget('category-files'),
    fallback: SEARCH_FIELD,
    title: '查看与打包分类',
    description: '在分类结果中使用「查看文件」预览内容。勾选需要的分类后，使用「下载 ZIP」打包。'
  }];
  if (profile === 'images') return [...steps, {
    selector: tourTarget('file-select'),
    fallback: SEARCH_FIELD,
    title: '素材预览与下载',
    description: '勾选单个文件后，可在「批量下载」中下载 ZIP。要下载整类素材，在搜索框上方切到「按分类下载 ZIP」。'
  }];
  return [...steps, {
    selector: tourTarget('article'),
    fallback: SEARCH_FIELD,
    title: '阅读 Wiki 词条',
    description: '点击结果标题可打开原词条，也可以通过「Wiki 导航」按主题浏览。'
  }];
}

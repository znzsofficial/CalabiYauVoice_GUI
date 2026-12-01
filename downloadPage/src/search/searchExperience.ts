import type { ProfileValue } from './searchTypes';

export const SEARCH_TASKS = [
  { profile: 'voiceSubtitle', title: '角色语音与字幕', description: '多语言台词试听、音频与字幕批量导出', icon: 'lucide:audio-lines' },
  { profile: 'images', title: '图片与文件素材', description: '高清立绘、壁纸、图标预览与批量打包', icon: 'lucide:images' },
  { profile: 'default', title: 'Wiki 词条检索', description: '角色设定、武器数值、地图与系统玩法资料', icon: 'lucide:book-open' }
] as const;

export function searchTask(profile: ProfileValue): 'voice' | 'assets' | 'wiki' {
  if (profile === 'voiceSubtitle') return 'voice';
  if (profile === 'images' || profile === 'categoryDownload' || profile === 'voiceCategory') return 'assets';
  return 'wiki';
}

export function initialSearchProfile(params: URLSearchParams): ProfileValue {
  const profile = params.get('mode');
  if (['voiceSubtitle', 'images', 'default', 'all', 'advanced', 'voiceCategory', 'categoryDownload'].includes(profile || '')) return profile as ProfileValue;
  // Existing navigation links with ?q= remain Wiki searches, not voice filters.
  return params.get('q')?.trim() ? 'default' : 'voiceSubtitle';
}

export function searchGuide(profile: ProfileValue) {
  if (profile === 'voiceSubtitle') return {
    title: '角色语音与字幕',
    description: '收录中、日、英角色语音台词，支持在线试听及音频与 TXT 字幕打包下载。',
    placeholder: '筛选角色或台词…',
    examples: ['星绘', '信', '芙拉薇娅']
  };
  if (profile === 'categoryDownload' || profile === 'voiceCategory') return {
    title: profile === 'voiceCategory' ? '语音分类目录' : '分类资源打包',
    description: profile === 'voiceCategory' ? 'Wiki 分类音频预览与批量下载。' : 'Wiki 分类文件预览与批量打包。',
    placeholder: '搜索分类名称，例如：角色、武器、时装…',
    examples: profile === 'voiceCategory' ? ['语音', '星绘'] : ['角色', '武器', '时装']
  };
  if (profile === 'images') return {
    title: '图片与文件素材',
    description: 'Wiki 立绘、壁纸、图标及其他附件，支持在线预览与 ZIP 打包。',
    placeholder: '搜索立绘、壁纸、图标、道具…',
    examples: ['星绘', '壁纸', '头像']
  };
  return {
    title: 'Wiki 词条检索',
    description: '卡拉彼丘角色设定、武器数据、地图、玩法与活动资料。',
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
    description: '三个入口分别用于下载角色语音、找素材和查 Wiki。语音与字幕下载在第一项。'
  }];

  if (profile === 'voiceSubtitle') return [...steps, {
    selector: SEARCH_FIELD,
    title: '筛选角色或台词',
    description: '输入角色名即可筛选，例如「星绘」。按一句对白找角色时，可以使用「台词全文检索」。'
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
    title: '搜索关键词',
    description: isCategory
      ? '输入分类主题，例如「角色」或「时装」，再点击「搜索」；下方也有快捷检索。'
      : '输入关键词后点击「搜索」或按回车。「快捷检索」可直接查看示例结果。'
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
    description: '结果中的缩略图可打开预览。勾选所需文件后，在「批量下载」中使用「下载 ZIP」。'
  }];
  return [...steps, {
    selector: tourTarget('article'),
    fallback: '.idle-portal-btn',
    title: '阅读 Wiki 词条',
    description: '点击结果标题可打开原词条，也可以通过「Wiki 导航」按主题浏览。'
  }];
}

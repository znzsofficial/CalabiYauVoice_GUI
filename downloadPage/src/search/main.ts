import { mount } from 'svelte';
import SearchApp from './SearchApp.svelte';
import '../../base.css';
import '../../search/search.css';
import './voice/voice-dialog.css';
import './search-experience.css';

const target = document.getElementById('search-app');

if (!target) {
  throw new Error('Missing #search-app mount target');
}

mount(SearchApp, { target });

import test from 'node:test';
import assert from 'node:assert/strict';
import { SEARCH_TASKS, initialSearchProfile, searchTask, searchTourSteps } from '../src/search/searchExperience.ts';
import { layoutSearchTour } from '../src/search/searchTourLayout.ts';
import { claimPreview, createAudioPreview, releasePreview } from '../src/search/preview.ts';
import { lightboxOffset } from '../src/search/lightboxTransform.ts';

test('zoom follows a moving pinch center after panning and clamps to the visible image', () => {
  // The point 60px from the image center starts under the fingers at x=100.
  const offset = lightboxOffset(40, 100, 125, 2, 1200, 500);
  assert.equal(offset + 60 * 2, 125);
  assert.equal(lightboxOffset(offset, 125, 100, 0.5, 600, 500), 40);
  assert.equal(lightboxOffset(40, 0, -500, 1, 600, 500), -50);
  assert.equal(lightboxOffset(-50, 100, 100, 0.5, 300, 500), 0);
});

test('voice download is the first task and the default landing surface', () => {
  assert.deepEqual(SEARCH_TASKS.map(task => task.profile), ['voiceSubtitle', 'images', 'exactFiles', 'default']);
  assert.equal(initialSearchProfile(new URLSearchParams()), 'voiceSubtitle');
  assert.equal(initialSearchProfile(new URLSearchParams('q=')), 'voiceSubtitle');
});

test('legacy query links still open wiki; explicit task links work', () => {
  assert.equal(initialSearchProfile(new URLSearchParams('q=星绘')), 'default');
  assert.equal(initialSearchProfile(new URLSearchParams('q=星绘&mode=voiceSubtitle')), 'voiceSubtitle');
  assert.equal(initialSearchProfile(new URLSearchParams('q=星绘&mode=voiceCategory')), 'voiceCategory');
  assert.equal(initialSearchProfile(new URLSearchParams('q=星绘&mode=categoryDownload')), 'categoryDownload');
  assert.equal(initialSearchProfile(new URLSearchParams('mode=images')), 'images');
  assert.equal(initialSearchProfile(new URLSearchParams('mode=exactFiles')), 'exactFiles');
  assert.equal(initialSearchProfile(new URLSearchParams('mode=bogus')), 'voiceSubtitle');
  assert.equal(initialSearchProfile(new URLSearchParams('q=星绘&mode=bogus')), 'default');
});

test('every legacy tool stays reachable under a clear task', () => {
  assert.equal(searchTask('voiceSubtitle'), 'voiceSubtitle');
  assert.equal(searchTask('exactFiles'), 'exactFiles');
  for (const profile of ['images', 'categoryDownload', 'voiceCategory']) assert.equal(searchTask(profile), 'images');
  for (const profile of ['default', 'all', 'advanced']) assert.equal(searchTask(profile), 'default');
});

test('each search profile has a short tour with the relevant result target', () => {
  const voice = searchTourSteps('voiceSubtitle');
  assert.equal(voice.length, 5);
  assert.equal(voice[2].action, 'open-character');
  assert.equal(voice[3].action, 'select-line');
  assert.equal(voice[4].action, undefined);
  assert.ok(voice.slice(3).every(step => step.inCharacter));
  for (const [profile, lastTarget] of [
    ['images', 'file-select'],
    ['exactFiles', 'exact-file-zip'],
    ['categoryDownload', 'category-files'],
    ['voiceCategory', 'category-files'],
    ['default', 'article'],
    ['advanced', 'article'],
    ['all', 'article']
  ]) {
    const steps = searchTourSteps(profile);
    assert.equal(steps.length, 3);
    assert.equal(steps.at(-1).selector, `[data-search-tour="${lastTarget}"]`);
  }
});

test('an edge control stays at the center of its spotlight', () => {
  const layout = layoutSearchTour({ width: 390, height: 844 }, { width: 350, height: 200 }, { left: 0, top: 730, right: 32, bottom: 760 });
  assert.equal(layout.spotlight.x, 16);
  assert.equal(layout.spotlight.y, 745);
  assert.equal(layout.left, 20);
  assert.ok(layout.pointer.pointsDown);
  assert.ok(layout.pointer.x > layout.left && layout.pointer.x < layout.left + 350);
  assert.ok(layout.top + layout.maxHeight < layout.spotlight.y - layout.spotlight.radius);
});

test('guide cards stay centered on phones regardless of the highlighted control', () => {
  const viewport = { width: 430, height: 860 };
  const panel = { width: 350, height: 200 };
  for (const left of [12, 370]) {
    const layout = layoutSearchTour(viewport, panel, { left, top: 80, right: left + 44, bottom: 124 });
    assert.equal(layout.left, (viewport.width - panel.width) / 2);
    assert.equal(layout.pointer.pointsDown, false);
    assert.ok(layout.top > layout.spotlight.y + layout.spotlight.radius);
  }
});

test('the guide card reduces its height to leave the spotlight clear in a short viewport', () => {
  for (const height of [240, 320, 396]) {
    const layout = layoutSearchTour({ width: 320, height }, { width: 296, height: 218 }, {
      left: 0, top: height / 2, right: 36, bottom: height / 2 + 20
    });
    assert.ok(layout.top >= 12 && layout.left + 296 <= 308);
    assert.ok(layout.maxHeight < 218);
    assert.ok(layout.top + layout.maxHeight < layout.spotlight.y - layout.spotlight.radius);
  }
});

test('the panel keeps its skip control accessible when no space remains around the target', () => {
  const layout = layoutSearchTour({ width: 375, height: 140 }, { width: 351, height: 218 }, {
    left: 5, top: 56, right: 49, bottom: 84
  });
  assert.equal(layout.spotlight, null);
  assert.equal(layout.top, 12);
  assert.equal(layout.maxHeight, 116);
});

test('late media callbacks cannot change a newer preview or close another owner', async t => {
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, 'Audio');
  const players = [];
  Object.defineProperty(globalThis, 'Audio', { configurable: true, value: class extends EventTarget {
    currentTime = 0;
    duration = 4;
    pauses = 0;
    attempts = [];
    constructor() { super(); players.push(this); }
    removeAttribute() { this.src = ''; }
    load() {}
    pause() { this.pauses++; }
    play() {
      const attempt = Promise.withResolvers();
      this.attempts.push(attempt);
      return attempt.promise;
    }
  } });
  const images = t.mock.fn();
  const categoryUpdates = [];
  const voiceUpdates = [];
  const category = createAudioPreview(state => categoryUpdates.push(state));
  const voice = createAudioPreview(state => voiceUpdates.push(state));
  t.after(() => {
    category.stop();
    voice.stop();
    releasePreview(images);
    if (descriptor) Object.defineProperty(globalThis, 'Audio', descriptor);
    else delete globalThis.Audio;
  });

  claimPreview(images);
  const first = category.toggle('category.mp3');
  assert.equal(images.mock.callCount(), 1);
  const second = voice.toggle('voice.mp3');
  assert.equal(players[0].src, '');
  assert.equal(players[0].pauses, 1);
  assert.equal(categoryUpdates.at(-1).url, '');
  players[0].attempts[0].reject(new Error('late transient failure'));
  players[0].dispatchEvent(new Event('ended'));
  category.stop();
  releasePreview(images);
  await first;
  assert.deepEqual([voiceUpdates.at(-1).url, voiceUpdates.at(-1).playing], ['voice.mp3', true]);

  await voice.toggle('voice.mp3'); // Pause the pending play, then restart that same row.
  const third = voice.toggle('voice.mp3');
  players[1].attempts[0].reject(new Error('first play interrupted'));
  await second;
  assert.equal(voiceUpdates.at(-1).playing, true);
  claimPreview(images);
  players[1].attempts[1].resolve();
  await third;
  assert.deepEqual([players[1].src, voiceUpdates.at(-1).url, voiceUpdates.at(-1).playing], ['', '', false]);
  assert.equal(images.mock.callCount(), 1);
});

test('English tour keeps every interaction and target from the Chinese tour', () => {
  for (const profile of ['voiceSubtitle', 'images', 'exactFiles', 'categoryDownload', 'default']) {
    const zh = searchTourSteps(profile);
    const en = searchTourSteps(profile, true);
    const targets = steps => steps.map(({title, description, ...target}) => target);
    assert.deepEqual(targets(en), targets(zh));
    en.forEach((step, i) => {
      assert.notEqual(step.title, zh[i].title);
      assert.notEqual(step.description, zh[i].description);
    });
  }
});

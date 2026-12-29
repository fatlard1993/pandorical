import { join, posix } from 'node:path';

const ROOT = join(import.meta.dir, '..');

const INDEX = 'https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/pandorical';

// What ends every page: the way to the front page of the sites beside this one
const MORE = '\n\n---\n\n[More from fatlard1993](https://fatlard1993.github.io/)\n';

const HEADING = /^(#+) (.+)$/;

/**
 * A section of a markdown file, by its heading and without it: to the next heading as high, or higher.
 * @param {string} markdown - The file's text
 * @param {string} title - The heading, without its marks
 * @returns {string} The section's text
 */
export const sectionOf = (markdown, title) => {
	const lines = markdown.split('\n');
	let fenced = false;
	let depth;
	let start;

	for (const [index, line] of lines.entries()) {
		if (line.startsWith('```')) fenced = !fenced;

		const [, marks, text] = (!fenced && HEADING.exec(line)) || [];

		if (!marks) continue;
		if (start !== undefined && marks.length <= depth) return lines.slice(start, index).join('\n').trim();
		if (start === undefined && text === title) {
			depth = marks.length;
			start = index + 1;
		}
	}

	if (start === undefined) throw new Error(`README.md has no section "${title}"`);

	return lines.slice(start).join('\n').trim();
};

/**
 * A page's text with each `<!-- README: Title -->` line replaced by that section of the README, so what both say is
 * written once. Its links are turned to work from where the page is.
 * @param {string} source - The page's path in the repository
 * @param {string} markdown - The page's text
 * @param {string} readme - The README's
 * @returns {string} The page whole
 */
export const withReadme = (source, markdown, readme) => {
	const up = posix.relative(posix.dirname(source), '.');

	return markdown.replace(/^<!-- README: (.+) -->$/gm, (match, title) =>
		sectionOf(readme, title).replace(/\]\((?![a-z]+:|#)/g, `](${up}/`),
	);
};

/**
 * A page's text as the site shows it.
 * @param {string} source - Its path in the repository
 * @returns {Promise<string>} The markdown
 */
export const read = async source => {
	const [markdown, readme] = await Promise.all(
		[source, 'README.md'].map(path => Bun.file(join(ROOT, path)).text()),
	);

	return `${withReadme(source, markdown, readme)}${MORE}`;
};

/** This repository as a docs site: what the library's buildSite needs to know about it, its pages grouped by reader. */
export const site = {
	name: 'Pandorical',
	title: 'Pandorical: one mod to install, and the server draws the rest',
	repository: 'https://github.com/fatlard1993/pandorical',
	address: 'https://fatlard1993.github.io/pandorical/',
	preview: 'screenshots/server-drawn.jpg',
	groups: [
		{
			title: 'Pandorical',
			pages: [
				{
					source: 'site/pages/home.md',
					route: '',
					title: 'What it is',
					links: [
						{ text: 'A server asked me to install it', href: 'install/' },
						{ text: 'Get it on ender index', href: INDEX },
					],
				},
			],
		},
		{
			title: 'For players',
			pages: [
				{ source: 'site/pages/install.md', route: 'install/', title: 'Installing it' },
				{ source: 'docs/what-a-server-can-show-you.md' },
				{ source: 'docs/in-your-game.md' },
				{ source: 'docs/mod-menu.md' },
			],
		},
		{
			title: 'For server owners',
			pages: [
				{ source: 'site/pages/server-owners.md', route: 'server-owners/', title: 'Running it on a server' },
				{ source: 'docs/server-switches.md' },
				{ source: 'docs/trust.md' },
				{ source: 'docs/works-with-other-mods.md' },
			],
		},
		{
			title: 'For mod makers',
			pages: [
				{ source: 'site/pages/mod-makers.md', route: 'mod-makers/', title: 'Building a mod on it' },
				{ source: 'DEVELOPMENT.md', route: 'development/', title: 'The API' },
				{ source: 'MIGRATING-FROM-CLOTH.md', route: 'migrating-from-cloth/', title: 'Moving off Cloth Config' },
			],
		},
	],
};

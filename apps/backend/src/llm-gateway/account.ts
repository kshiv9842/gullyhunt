/**
 * Account deletion (owner, 2 Dec 2026; Google Play's rule): everything stored about a player is
 * deleted, and they are removed from other players' hunts and crews. Runs on the server with the
 * service account because firestore.rules (on purpose) never let the app delete points lines.
 * The app then deletes the Firebase sign-in itself.
 *
 * Not kept: profile, points lines, flags / empire records, place history, leaderboard row, own
 * feed posts (with photo, likes, reports), own hunts, feedback, village answers.
 * Left as is (no personal data): likes they gave on others' posts (only a date) and lands on the
 * Empire map (a random colour tag that nothing links to them once their private record is gone).
 */
import { contains, eq, type FsDoc, plain, seg, str, type Store } from './firestore.ts';

export interface DeleteCounts {
  docs: number;
  huntsLeft: number;
  crewsLeft: number;
}

const BATCH = 450;
const USER_SUBCOLLECTIONS = ['ledger', 'flags', 'empire', 'history'];

async function commitAll(store: Store, writes: unknown[]): Promise<void> {
  for (let i = 0; i < writes.length; i += BATCH) await store.commit(writes.slice(i, i + BATCH));
}

/** All document names of `collectionId` under `parent`, page by page (deleting as it goes). */
async function deleteAll(store: Store, parent: string, collectionId: string, where?: unknown): Promise<number> {
  let n = 0;
  for (let page = 0; page < 100; page++) {
    const docs = await store.query(parent, collectionId, where, ['__name__'], 300);
    if (docs.length === 0) break;
    await commitAll(store, docs.map((d) => ({ delete: d.name })));
    n += docs.length;
    if (docs.length < 300) break;
  }
  return n;
}

const rel = (store: Store, d: FsDoc) => d.name.slice(store.name('').length);

export async function deleteAccount(store: Store, uid: string): Promise<DeleteCounts> {
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(uid)) throw new Error('bad uid');
  let docs = 0;

  // The player's own records.
  for (const sub of USER_SUBCOLLECTIONS) docs += await deleteAll(store, `users/${uid}`, sub);

  // Feed posts: photo, likes and reports under each, then the post.
  for (const post of await store.query('', 'posts', eq('authorUid', str(uid)), ['__name__'], 500)) {
    const path = rel(store, post);
    for (const sub of ['image', 'likes', 'reports']) docs += await deleteAll(store, path, sub);
    await store.commit([{ delete: post.name }]);
    docs++;
  }

  // Hunts: theirs are deleted; in other players' hunts they are taken off the team.
  const writes: unknown[] = [];
  let huntsLeft = 0;
  for (const h of await store.query('', 'hunts', contains('memberUids', str(uid)), ['creatorUid'], 500)) {
    if (plain(h.fields?.creatorUid) === uid) { writes.push({ delete: h.name }); docs++; continue; }
    writes.push({
      update: { name: h.name, fields: {} },
      updateMask: { fieldPaths: [`routes.${seg(uid)}`] },
      updateTransforms: [{ fieldPath: 'memberUids', removeAllFromArray: { values: [str(uid)] } }],
      currentDocument: { exists: true },
    });
    huntsLeft++;
  }

  // Crews: a crew they lead ends; otherwise they leave it (name removed too).
  let crewsLeft = 0;
  for (const c of await store.query('', 'crews', contains('memberUids', str(uid)), ['leaderUid'], 200)) {
    if (plain(c.fields?.leaderUid) === uid) { writes.push({ delete: c.name }); docs++; continue; }
    writes.push({
      update: { name: c.name, fields: {} },
      updateMask: { fieldPaths: [`memberNames.${seg(uid)}`] },
      updateTransforms: [{ fieldPath: 'memberUids', removeAllFromArray: { values: [str(uid)] } }],
      currentDocument: { exists: true },
    });
    crewsLeft++;
  }

  // Feedback and village answers they sent, the public leaderboard row, then the profile.
  for (const col of ['feedback', 'civicReports']) {
    for (const d of await store.query('', col, eq('uid', str(uid)), ['__name__'], 500)) { writes.push({ delete: d.name }); docs++; }
  }
  writes.push({ delete: store.name(`leaderboard/${uid}`) }, { delete: store.name(`users/${uid}`) });
  docs += 2;
  await commitAll(store, writes);
  return { docs, huntsLeft, crewsLeft };
}

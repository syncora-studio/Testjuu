import { store, actions, displayName, photoUrl } from "./state.js";
import { desiredPresence, presenceLabel } from "./presence.js";
import {
  $,
  el,
  resolvedPosterUrl,
  formatTimecode,
  normalizeFriendCode,
  generateFriendCode,
  sanitizeAvatarValue,
  sanitizeUsernameValue,
  buildSocialUrl,
  renderAvatarPreviewEl,
  compressAvatarFileToDataUrl,
  showToast,
  showErrorBox,
} from "./dom.js";

let webOnboardingPrompted = false;
let pendingProfilePhoto = "";
let profileModalIsOnboarding = false;
let profilePreviousFocus = null;

// Presence is published at transitions and at most once every four minutes.
let presenceCode = "";
let presenceLastActivity = Date.now();
let presenceLastSent = 0;
let presenceLastState = "";
let presenceTimer = null;
let presenceWrite = Promise.resolve();
const friendPresence = new Map();
const presenceSubscriptions = new Map();

export function applyProfileHeaderUi() {
  const name = (store.userProfile?.displayName || displayName()).trim();
  const avatarRaw = sanitizeAvatarValue(store.userProfile?.photoUrl || photoUrl());
  if ($("lobby-user-name")) $("lobby-user-name").textContent = name;
  const imgEl = $("lobby-avatar");
  const fbEl = $("lobby-avatar-fallback");
  if (avatarRaw && !avatarRaw.startsWith("preset:")) {
    if (imgEl) {
      imgEl.src = avatarRaw;
      imgEl.classList.remove("hidden");
    }
    if (fbEl) fbEl.classList.add("hidden");
  } else {
    if (imgEl) imgEl.classList.add("hidden");
    if (fbEl) {
      fbEl.textContent = name.charAt(0).toUpperCase() || "G";
      fbEl.className = "avatar";
      if (avatarRaw.startsWith("preset:")) {
        fbEl.classList.add(`preset-${avatarRaw.slice(7)}`);
      }
      fbEl.classList.remove("hidden");
    }
  }
  const code = store.userProfile?.friendCode || "------";
  if ($("friends-my-code")) $("friends-my-code").textContent = code;
  if ($("profile-friend-code")) $("profile-friend-code").textContent = code;
  startPresence();
}

async function syncFriendCodeEntry(code, name, photo, bio, username = "", tiktok = "", youtube = "", instagram = "") {
  if (!store.currentUser || !/^[A-Z0-9]{6,8}$/.test(code)) return;
  const { doc, getDoc, serverTimestamp, setDoc, updateDoc } = store.fsApi;
  try {
    const codeRef = doc(store.db, "friendCodes", code);
    const snap = await getDoc(codeRef);
    const safeName = String(name || displayName()).trim().slice(0, 60) || "Observer";
    const safeBio = String(bio || "").trim().slice(0, 160);
    const safePhoto = sanitizeAvatarValue(photo || photoUrl());
    const safeUsername = sanitizeUsernameValue(username);
    const common = {
      displayName: safeName,
      photoUrl: safePhoto,
      bio: safeBio,
      username: safeUsername,
      tiktok: String(tiktok || "").trim().slice(0, 120),
      youtube: String(youtube || "").trim().slice(0, 120),
      instagram: String(instagram || "").trim().slice(0, 120),
      updatedAt: serverTimestamp(),
    };
    if (snap.exists() && snap.data()?.userId === store.currentUser.uid) {
      await updateDoc(codeRef, common);
    } else if (!snap.exists()) {
      await setDoc(codeRef, {
        userId: store.currentUser.uid,
        code,
        ...common,
        createdAt: serverTimestamp(),
      });
    }
  } catch (err) {
    console.warn("Friend code sync error:", err);
  }
}

async function allocateUniqueFriendCode() {
  const { doc, getDoc } = store.fsApi;
  for (let i = 0; i < 6; i += 1) {
    const candidate = generateFriendCode();
    try {
      const snap = await getDoc(doc(store.db, "friendCodes", candidate));
      if (!snap.exists() || snap.data()?.userId === store.currentUser?.uid) return candidate;
    } catch {
      return candidate;
    }
  }
  return generateFriendCode();
}

export async function upsertUserProfile(lastRoomCode = null) {
  if (!store.currentUser) return;
  const { doc, getDoc, serverTimestamp, setDoc, updateDoc } = store.fsApi;
  try {
    const ref = doc(store.db, "users", store.currentUser.uid);
    const snap = await getDoc(ref);
    if (snap.exists()) {
      const existing = snap.data() || {};
      const existingName = String(existing.displayName || "").trim();
      const existingBio = String(existing.bio || "").slice(0, 160);
      const existingPhoto = sanitizeAvatarValue(existing.photoUrl || photoUrl());
      const existingUsername = sanitizeUsernameValue(existing.username || "");
      const existingTiktok = String(existing.tiktok || "").trim().slice(0, 120);
      const existingYoutube = String(existing.youtube || "").trim().slice(0, 120);
      const existingInstagram = String(existing.instagram || "").trim().slice(0, 120);
      let friendCode = normalizeFriendCode(existing.friendCode || "");
      if (friendCode.length < 6) {
        friendCode = await allocateUniqueFriendCode();
      }
      const nextName = existingName || displayName();
      const payload = {
        displayName: nextName.slice(0, 60),
        photoUrl: existingPhoto,
        bio: existingBio,
        friendCode,
        updatedAt: serverTimestamp(),
      };
      if (lastRoomCode) payload.lastRoomCode = lastRoomCode;
      await updateDoc(ref, payload);
      store.userProfile = { userId: store.currentUser.uid, ...existing, ...payload };
      await syncFriendCodeEntry(
        friendCode, nextName, existingPhoto, existingBio,
        existingUsername, existingTiktok, existingYoutube, existingInstagram
      );
    } else {
      const friendCode = await allocateUniqueFriendCode();
      const nextName = displayName().slice(0, 60);
      const nextPhoto = sanitizeAvatarValue(photoUrl());
      const payload = {
        userId: store.currentUser.uid,
        displayName: nextName,
        photoUrl: nextPhoto,
        bio: "",
        username: "",
        tiktok: "",
        youtube: "",
        instagram: "",
        profileCompleted: false,
        friendCode,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      };
      if (lastRoomCode) payload.lastRoomCode = lastRoomCode;
      await setDoc(ref, payload);
      store.userProfile = { ...payload };
      await syncFriendCodeEntry(friendCode, nextName, nextPhoto, "");
    }
    applyProfileHeaderUi();
    if (!webOnboardingPrompted && store.userProfile && !store.userProfile.profileCompleted && !store.userProfile.username) {
      webOnboardingPrompted = true;
      openProfileModal(true);
    }
  } catch (err) {
    console.warn("Profile sync error:", err);
  }
}

async function saveUserProfile({ displayNameRaw, bioRaw, usernameRaw, photoRaw, tiktokRaw, youtubeRaw, instagramRaw, completed = true }) {
  if (!store.currentUser) return;
  const { doc, serverTimestamp, updateDoc } = store.fsApi;
  const nextName = String(displayNameRaw || "").trim().slice(0, 60);
  const nextBio = String(bioRaw || "").trim().slice(0, 160);
  const nextUsername = sanitizeUsernameValue(usernameRaw);
  const nextPhoto = sanitizeAvatarValue(photoRaw ?? store.userProfile?.photoUrl ?? photoUrl());
  const nextTiktok = String(tiktokRaw || "").trim().slice(0, 120);
  const nextYoutube = String(youtubeRaw || "").trim().slice(0, 120);
  const nextInstagram = String(instagramRaw || "").trim().slice(0, 120);
  if (!nextName) throw new Error("Display name is required.");
  const ref = doc(store.db, "users", store.currentUser.uid);
  const friendCode = normalizeFriendCode(store.userProfile?.friendCode || "") || (await allocateUniqueFriendCode());
  const payload = {
    displayName: nextName,
    bio: nextBio,
    username: nextUsername,
    photoUrl: nextPhoto,
    tiktok: nextTiktok,
    youtube: nextYoutube,
    instagram: nextInstagram,
    profileCompleted: Boolean(completed),
    friendCode,
    updatedAt: serverTimestamp(),
  };
  await updateDoc(ref, payload);
  store.userProfile = { ...(store.userProfile || {}), ...payload };
  await syncFriendCodeEntry(
    friendCode, nextName, nextPhoto, nextBio,
    nextUsername, nextTiktok, nextYoutube, nextInstagram
  );
  applyProfileHeaderUi();
}

export function publishPresence(forcedState = "") {
  if (!store.backendReady || !store.currentUser || !presenceCode || !navigator.onLine) return;
  const { doc, serverTimestamp, updateDoc } = store.fsApi;
  const state = forcedState || desiredPresence({
    visible: !document.hidden,
    online: navigator.onLine,
    lastActivityMs: presenceLastActivity,
  });
  const now = Date.now();
  if (state === presenceLastState && now - presenceLastSent < 4 * 60 * 1000) return;
  const code = presenceCode;
  presenceLastState = state;
  presenceLastSent = now;
  presenceWrite = presenceWrite.catch(() => {}).then(() =>
    updateDoc(doc(store.db, "friendCodes", code), {
      presenceState: state,
      presenceUpdatedAt: serverTimestamp(),
    })
  ).catch(() => {
    if (presenceCode === code) presenceLastSent = 0;
  });
}

export function startPresence() {
  const code = normalizeFriendCode(store.userProfile?.friendCode || "");
  if (!store.currentUser || !/^[A-Z0-9]{6,8}$/.test(code) || code === presenceCode) return;
  stopPresence();
  presenceCode = code;
  presenceLastActivity = Date.now();
  publishPresence();
  presenceTimer = setInterval(() => {
    publishPresence();
    updateFriendPresenceLabels();
  }, 60 * 1000);
}

export function stopPresence() {
  if (presenceTimer) clearInterval(presenceTimer);
  presenceTimer = null;
  presenceCode = "";
  presenceLastState = "";
  presenceLastSent = 0;
  clearFriendPresence();
}

export function clearFriendPresence() {
  for (const unsubscribe of presenceSubscriptions.values()) unsubscribe();
  presenceSubscriptions.clear();
  friendPresence.clear();
}

function updateFriendPresenceLabels() {
  document.querySelectorAll("[data-presence-code]").forEach((node) => {
    const entry = friendPresence.get(node.dataset.presenceCode);
    const state = presenceLabel(entry?.state, entry?.updatedAt);
    node.dataset.state = state;
    node.textContent = ({ online: "Online", afk: "Away (AFK)", offline: "Offline", unknown: "Status unavailable" })[state];
  });
}

export function syncFriendPresence() {
  if (store.lobbyTab !== "friends" || !store.currentUser || !store.db) {
    clearFriendPresence();
    return;
  }
  const { doc, onSnapshot } = store.fsApi;
  const codes = new Set(
    store.friendsList.map((f) => normalizeFriendCode(f.friendCode || "")).filter((code) => /^[A-Z0-9]{6,8}$/.test(code))
  );
  for (const [code, unsubscribe] of presenceSubscriptions) {
    if (!codes.has(code)) {
      unsubscribe();
      presenceSubscriptions.delete(code);
      friendPresence.delete(code);
    }
  }
  for (const code of codes) {
    if (presenceSubscriptions.has(code)) continue;
    const unsubscribe = onSnapshot(doc(store.db, "friendCodes", code), (snap) => {
      const data = snap.data() || {};
      friendPresence.set(code, {
        state: data.presenceState,
        updatedAt: data.presenceUpdatedAt?.toMillis?.() || 0,
      });
      updateFriendPresenceLabels();
    }, () => {
      friendPresence.delete(code);
      updateFriendPresenceLabels();
    });
    presenceSubscriptions.set(code, unsubscribe);
  }
  updateFriendPresenceLabels();
}

export function cleanupFriends() {
  clearFriendPresence();
  if (store.unsubFriends) {
    store.unsubFriends();
    store.unsubFriends = null;
  }
  store.friendsList = [];
  updateFriendsBadge();
}

function updateFriendsBadge() {
  const badge = $("lobby-friends-badge");
  if (badge) {
    badge.textContent = String(store.friendsList.length);
    badge.classList.toggle("hidden", store.friendsList.length === 0);
  }
  if ($("friends-count")) $("friends-count").textContent = String(store.friendsList.length);
}

export function startFriendsListener() {
  cleanupFriends();
  if (!store.currentUser) return;
  const { collection, onSnapshot } = store.fsApi;
  const q = collection(store.db, "users", store.currentUser.uid, "friends");
  store.unsubFriends = onSnapshot(
    q,
    (snap) => {
      store.friendsList = snap.docs
        .map((d) => ({ friendUid: d.id, ...d.data() }))
        .sort((a, b) => String(a.displayName || "").localeCompare(String(b.displayName || "")));
      updateFriendsBadge();
      renderFriendsList();
      syncFriendPresence();
    },
    (err) => console.warn("Friends listener error:", err)
  );
}

export function renderFriendsList() {
  const filter = String($("friends-search")?.value || "").trim().toLocaleLowerCase();
  const visibleFriends = store.friendsList.filter((friend) =>
    [friend.displayName, friend.username, friend.friendCode]
      .some((value) => String(value || "").toLocaleLowerCase().includes(filter))
  );
  const host = $("friends-list");
  if (!host) return;
  host.replaceChildren();
  if (store.friendsList.length === 0) {
    const empty = el("div", "console-card");
    empty.style.gridColumn = "1 / -1";
    empty.style.alignItems = "center";
    empty.style.textAlign = "center";
    empty.appendChild(el("div", "micro", "NO FRIENDS YET"));
    empty.appendChild(el("p", "auth-desc", "Share your friend code from your profile or enter a friend's code above."));
    host.appendChild(empty);
    return;
  }
  if (!visibleFriends.length) {
    host.appendChild(el("p", "friends-no-results", "No friends match your search."));
    return;
  }
  for (const friend of visibleFriends) {
    const card = el("article", "friend-card");
    const safePhoto = sanitizeAvatarValue(friend.photoUrl || "");
    if (safePhoto && !safePhoto.startsWith("preset:")) {
      const img = el("img", "avatar");
      img.src = safePhoto;
      img.loading = "lazy";
      img.decoding = "async";
      img.alt = friend.displayName || "Friend";
      card.appendChild(img);
    } else {
      const av = el("div", "avatar", (friend.displayName || "F").charAt(0).toUpperCase());
      if (safePhoto.startsWith("preset:")) av.classList.add(`preset-${safePhoto.slice(7)}`);
      card.appendChild(av);
    }
    const meta = el("div", "friend-card-meta");
    meta.appendChild(el("strong", "", friend.displayName || "Friend"));
    const bits = [];
    if (friend.username) bits.push(`@${friend.username}`);
    if (friend.bio || friend.friendCode) bits.push(friend.bio || friend.friendCode);
    meta.appendChild(el("span", "", bits.join(" · ") || "Connected"));
    const socials = [
      ["TikTok", buildSocialUrl("tiktok", friend.tiktok)],
      ["YouTube", buildSocialUrl("youtube", friend.youtube)],
      ["IG", buildSocialUrl("instagram", friend.instagram)],
    ].filter(([, url]) => Boolean(url));
    if (socials.length > 0) {
      const sRow = el("div", "friend-socials");
      for (const [label, url] of socials) {
        const a = el("a", "friend-social-chip", label);
        a.href = url;
        a.target = "_blank";
        a.rel = "noopener noreferrer";
        sRow.appendChild(a);
      }
      meta.appendChild(sRow);
    }
    const status = el("span", "presence-label", "Status unavailable");
    status.dataset.presenceCode = normalizeFriendCode(friend.friendCode || "");
    meta.appendChild(status);
    card.appendChild(meta);
    const rmBtn = el("button", "btn-ghost btn-compact", "Remove");
    rmBtn.type = "button";
    rmBtn.addEventListener("click", () => {
      if (window.confirm(`Remove ${friend.displayName || "this friend"} from your friends?`)) {
        removeFriend(friend.friendUid);
      }
    });
    card.appendChild(rmBtn);
    host.appendChild(card);
  }
  updateFriendPresenceLabels();
}

async function addFriendByCode(rawCode) {
  showErrorBox("friends-error", "");
  if (!store.currentUser) return;
  const { doc, getDoc, serverTimestamp, setDoc, updateDoc } = store.fsApi;
  const code = normalizeFriendCode(rawCode);
  if (code.length < 6 || code.length > 8) {
    showErrorBox("friends-error", "Enter a valid 6-8 character friend code.");
    return;
  }
  if (code === store.userProfile?.friendCode) {
    showErrorBox("friends-error", "That is your own friend code.");
    return;
  }
  const snap = await getDoc(doc(store.db, "friendCodes", code));
  if (!snap.exists()) {
    showErrorBox("friends-error", `No user found for code ${code}.`);
    return;
  }
  const entry = snap.data() || {};
  if (!entry.userId || entry.userId === store.currentUser.uid) {
    showErrorBox("friends-error", "Cannot add yourself as a friend.");
    return;
  }
  const fRef = doc(store.db, "users", store.currentUser.uid, "friends", entry.userId);
  const fSnap = await getDoc(fRef);
  const basePayload = {
    friendCode: code,
    displayName: String(entry.displayName || "Friend").slice(0, 60),
    photoUrl: sanitizeAvatarValue(entry.photoUrl || ""),
    bio: String(entry.bio || "").slice(0, 160),
    username: sanitizeUsernameValue(entry.username || ""),
    tiktok: String(entry.tiktok || "").trim().slice(0, 120),
    youtube: String(entry.youtube || "").trim().slice(0, 120),
    instagram: String(entry.instagram || "").trim().slice(0, 120),
    updatedAt: serverTimestamp(),
  };
  if (fSnap.exists()) {
    await updateDoc(fRef, basePayload);
  } else {
    await setDoc(fRef, {
      friendUid: entry.userId,
      ...basePayload,
      createdAt: serverTimestamp(),
    });
  }
  if ($("friend-code-input")) $("friend-code-input").value = "";
  showToast(`Added ${basePayload.displayName} as a friend`);
}

async function removeFriend(friendUid) {
  if (!store.currentUser || !friendUid) return;
  const { deleteDoc, doc } = store.fsApi;
  try {
    await deleteDoc(doc(store.db, "users", store.currentUser.uid, "friends", friendUid));
    showToast("Friend removed");
  } catch (err) {
    showToast(err?.message || "Unable to remove friend.");
  }
}

export function cleanupHistory() {
  if (store.unsubHistory) {
    store.unsubHistory();
    store.unsubHistory = null;
  }
  store.historyList = [];
}

export function startHistoryListener() {
  cleanupHistory();
  if (!store.currentUser) return;
  const { collection, onSnapshot } = store.fsApi;
  const q = collection(store.db, "users", store.currentUser.uid, "history");
  store.unsubHistory = onSnapshot(
    q,
    (snap) => {
      store.historyList = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.updatedAt?.toMillis?.() || Date.now()) - (a.updatedAt?.toMillis?.() || Date.now()))
        .slice(0, 40);
      renderHistoryList();
    },
    (err) => console.warn("History listener error:", err)
  );
}

function computeHistoryEntryId(mediaUrl) {
  let h = 2166136261;
  const s = String(mediaUrl || "");
  for (let i = 0; i < s.length; i += 1) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return `h_${(h >>> 0).toString(36)}`;
}

export async function recordWatchHistory(room) {
  if (!store.currentUser || !room || !room.mediaUrl || room.mediaType === "NONE") return;
  const raw = String(room.mediaUrl || "").trim();
  if (!/^https?:\/\//i.test(raw) || raw.length < 8) return;
  const { doc, getDoc, serverTimestamp, setDoc, updateDoc } = store.fsApi;
  const allowedTypes = new Set(["YOUTUBE", "DIRECT", "HLS"]);
  const mediaType = allowedTypes.has(room.mediaType) ? room.mediaType : "DIRECT";
  const dedupeKey = `${room.roomCode || ""}|${raw}`;
  if (dedupeKey === store.lastRecordedHistoryKey) return;
  store.lastRecordedHistoryKey = dedupeKey;
  try {
    const entryId = computeHistoryEntryId(raw);
    const hRef = doc(store.db, "users", store.currentUser.uid, "history", entryId);
    const snap = await getDoc(hRef);
    const poster = resolvedPosterUrl(room);
    const safePoster = poster && poster.length >= 8 ? poster.slice(0, 1000) : "";
    const pos = Math.max(0, Math.min(86400000, Math.round(Number(room.positionMs) || 0)));
    const mutablePayload = {
      title: String(room.mediaTitle || room.title || "Watch Party").slice(0, 120),
      mediaUrl: raw.slice(0, 1000),
      posterUrl: safePoster,
      mediaType,
      youtubeId: String(room.youtubeId || "").slice(0, 32),
      roomCode: String(room.roomCode || store.activeRoomCode || "").slice(0, 16),
      positionMs: pos,
      updatedAt: serverTimestamp(),
    };
    if (snap.exists()) {
      await updateDoc(hRef, mutablePayload);
    } else {
      await setDoc(hRef, {
        ownerUid: store.currentUser.uid,
        ...mutablePayload,
        createdAt: serverTimestamp(),
      });
    }
  } catch (err) {
    console.warn("History record error:", err);
  }
}

async function deleteHistoryEntry(entryId) {
  if (!store.currentUser || !entryId) return;
  const { deleteDoc, doc } = store.fsApi;
  try {
    await deleteDoc(doc(store.db, "users", store.currentUser.uid, "history", entryId));
  } catch (err) {
    showToast(err?.message || "Unable to remove history item.");
  }
}

export function renderHistoryList() {
  const host = $("history-list");
  if (!host) return;
  host.replaceChildren();
  if (store.historyList.length === 0) {
    const empty = el("div", "console-card");
    empty.style.alignItems = "center";
    empty.style.textAlign = "center";
    empty.appendChild(el("div", "micro", "NO WATCH HISTORY YET"));
    empty.appendChild(el("p", "auth-desc", "Videos you load or play inside a room appear here automatically."));
    host.appendChild(empty);
    return;
  }
  for (const item of store.historyList) {
    const row = el("article", "history-card");
    const poster = resolvedPosterUrl(item);
    if (poster) {
      const img = el("img", "history-thumb");
      img.src = poster;
      img.loading = "lazy";
      img.decoding = "async";
      img.alt = "";
      img.onerror = () => {
        const fb = el("div", "history-thumb history-thumb-fallback", item.mediaType || "VIDEO");
        img.replaceWith(fb);
      };
      row.appendChild(img);
    } else {
      row.appendChild(el("div", "history-thumb history-thumb-fallback", item.mediaType || "VIDEO"));
    }
    const meta = el("div", "history-meta");
    meta.appendChild(el("strong", "", item.title || "Watch Party"));
    const bits = [item.mediaType || "VIDEO"];
    if (item.positionMs > 0) bits.push(formatTimecode(item.positionMs));
    if (item.roomCode) bits.push(item.roomCode);
    meta.appendChild(el("span", "", bits.join(" · ")));
    row.appendChild(meta);
    const watchBtn = el("button", "btn-outline btn-compact", "Watch");
    watchBtn.type = "button";
    watchBtn.addEventListener("click", () => {
      if (item.roomCode && /^[A-Z0-9]{6}$/.test(item.roomCode)) {
        actions.joinAndOpenRoom?.(item.roomCode);
      } else {
        if ($("create-title-input")) $("create-title-input").value = item.title || "";
        if ($("create-url-input")) $("create-url-input").value = item.mediaUrl || "";
        if ($("create-poster-input")) $("create-poster-input").value = poster || "";
        $("create-modal")?.classList.remove("hidden");
      }
    });
    row.appendChild(watchBtn);
    const delBtn = el("button", "btn-ghost btn-compact", "Remove");
    delBtn.type = "button";
    delBtn.addEventListener("click", () => deleteHistoryEntry(item.id));
    row.appendChild(delBtn);
    host.appendChild(row);
  }
}

function highlightSelectedPreset(val) {
  document.querySelectorAll(".avatar-preset-btn").forEach((btn) => {
    btn.classList.toggle("selected", btn.dataset.preset === val);
  });
}

function closeProfileModal() {
  $("profile-modal")?.classList.add("hidden");
  profilePreviousFocus?.focus?.({ preventScroll: true });
  profilePreviousFocus = null;
}

export function openProfileModal(isOnboarding = false) {
  profilePreviousFocus = document.activeElement;
  profileModalIsOnboarding = Boolean(isOnboarding);
  applyProfileHeaderUi();
  showErrorBox("profile-error", "");
  pendingProfilePhoto = sanitizeAvatarValue(store.userProfile?.photoUrl || photoUrl());
  const nameVal = store.userProfile?.displayName || displayName();
  if ($("profile-name-input")) $("profile-name-input").value = nameVal;
  if ($("profile-username-input")) $("profile-username-input").value = store.userProfile?.username || "";
  if ($("profile-bio-input")) $("profile-bio-input").value = store.userProfile?.bio || "";
  if ($("profile-tiktok-input")) $("profile-tiktok-input").value = store.userProfile?.tiktok || "";
  if ($("profile-youtube-input")) $("profile-youtube-input").value = store.userProfile?.youtube || "";
  if ($("profile-instagram-input")) $("profile-instagram-input").value = store.userProfile?.instagram || "";
  if ($("profile-modal-title")) {
    $("profile-modal-title").textContent = profileModalIsOnboarding ? "Set up your profile" : "Your profile";
  }
  if ($("profile-modal-sub")) {
    $("profile-modal-sub").textContent = profileModalIsOnboarding
      ? "Choose a photo, display name, username & optional socials."
      : "Synced with Android · pick a photo, username & socials.";
  }
  $("profile-code-wrap")?.classList.toggle("hidden", profileModalIsOnboarding);
  if ($("profile-cancel-btn")) $("profile-cancel-btn").textContent = profileModalIsOnboarding ? "Skip" : "Cancel";
  if ($("profile-save-btn")) $("profile-save-btn").textContent = profileModalIsOnboarding ? "Save & continue" : "Save profile";
  highlightSelectedPreset(pendingProfilePhoto);
  renderAvatarPreviewEl($("profile-avatar-preview"), pendingProfilePhoto, nameVal);
  $("profile-modal")?.classList.remove("hidden");
  $("profile-modal-title")?.focus({ preventScroll: true });
}

export function initFriendsProfileBindings() {
  for (const event of ["pointerdown", "keydown"]) {
    window.addEventListener(event, () => {
      const wasAway = Date.now() - presenceLastActivity >= 5 * 60 * 1000;
      presenceLastActivity = Date.now();
      if (wasAway) publishPresence();
    }, { passive: true });
  }
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden) presenceLastActivity = Date.now();
    publishPresence();
  });
  window.addEventListener("online", () => {
    presenceLastSent = 0;
    publishPresence();
  });
  window.addEventListener("pagehide", () => {
    store.voiceManager?.destroy();
    publishPresence("offline");
  });
  window.addEventListener("pageshow", () => {
    presenceLastActivity = Date.now();
    publishPresence();
  });

  $("friends-search")?.addEventListener("input", renderFriendsList);
  $("friends-refresh")?.addEventListener("click", () => {
    clearFriendPresence();
    syncFriendPresence();
  });

  $("profile-modal")?.addEventListener("keydown", (event) => {
    if (event.key === "Escape") {
      event.preventDefault();
      $("profile-cancel-btn")?.click();
      return;
    }
    if (event.key !== "Tab") return;
    const focusable = [...$("profile-modal").querySelectorAll(
      'button:not([disabled]), input:not([disabled]), textarea:not([disabled]), summary, a[href]'
    )].filter((node) => (node.getClientRects().length && !node.closest("details:not([open])")?.contains(node)) || node.tagName === "SUMMARY");
    if (!focusable.length) return;
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (event.shiftKey && (document.activeElement === first || document.activeElement === $("profile-modal-title"))) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  });
  $("open-profile-btn")?.addEventListener("click", () => openProfileModal(false));
  document.querySelectorAll(".avatar-preset-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      pendingProfilePhoto = btn.dataset.preset || "";
      highlightSelectedPreset(pendingProfilePhoto);
      renderAvatarPreviewEl($("profile-avatar-preview"), pendingProfilePhoto, $("profile-name-input")?.value || displayName());
    });
  });
  $("profile-photo-file")?.addEventListener("change", async (e) => {
    const file = e.target?.files?.[0];
    if (!file) return;
    showErrorBox("profile-error", "");
    try {
      pendingProfilePhoto = await compressAvatarFileToDataUrl(file);
      highlightSelectedPreset("");
      renderAvatarPreviewEl($("profile-avatar-preview"), pendingProfilePhoto, $("profile-name-input")?.value || displayName());
    } catch (err) {
      showErrorBox("profile-error", err?.message || "Could not process photo.");
    }
  });
  $("profile-cancel-btn")?.addEventListener("click", async () => {
    closeProfileModal();
    if (profileModalIsOnboarding && store.currentUser) {
      profileModalIsOnboarding = false;
      const { doc, serverTimestamp, updateDoc } = store.fsApi;
      try {
        await updateDoc(doc(store.db, "users", store.currentUser.uid), {
          profileCompleted: true,
          updatedAt: serverTimestamp(),
        });
        if (store.userProfile) store.userProfile.profileCompleted = true;
      } catch {}
    }
  });
  $("profile-copy-code-btn")?.addEventListener("click", async () => {
    const code = store.userProfile?.friendCode || "";
    if (!code) return;
    try {
      await navigator.clipboard.writeText(code);
      showToast(`Copied friend code ${code}`);
    } catch {
      showToast(`Friend code: ${code}`);
    }
  });
  $("friends-copy-code-btn")?.addEventListener("click", async () => {
    const code = store.userProfile?.friendCode || "";
    if (!code) return;
    try {
      await navigator.clipboard.writeText(code);
      showToast(`Copied friend code ${code}`);
    } catch {
      showToast(`Friend code: ${code}`);
    }
  });
  $("profile-save-btn")?.addEventListener("click", async () => {
    showErrorBox("profile-error", "");
    try {
      await saveUserProfile({
        displayNameRaw: $("profile-name-input")?.value,
        usernameRaw: $("profile-username-input")?.value || "",
        bioRaw: $("profile-bio-input")?.value,
        photoRaw: pendingProfilePhoto,
        tiktokRaw: $("profile-tiktok-input")?.value || "",
        youtubeRaw: $("profile-youtube-input")?.value || "",
        instagramRaw: $("profile-instagram-input")?.value || "",
        completed: true,
      });
      profileModalIsOnboarding = false;
      closeProfileModal();
      showToast("Profile saved");
    } catch (err) {
      showErrorBox("profile-error", err?.message || "Unable to save profile.");
    }
  });
  $("add-friend-btn")?.addEventListener("click", () => {
    addFriendByCode($("friend-code-input")?.value).catch((err) => {
      showErrorBox("friends-error", err?.message || "Unable to add friend.");
    });
  });
  $("add-friend-form")?.addEventListener("submit", (e) => {
    e.preventDefault();
    addFriendByCode($("friend-code-input")?.value).catch((err) => {
      showErrorBox("friends-error", err?.message || "Unable to add friend.");
    });
  });
}

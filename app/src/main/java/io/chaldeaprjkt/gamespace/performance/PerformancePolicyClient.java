/*
 * SPDX-FileCopyrightText: 2026 crDroid Android Project
 * SPDX-License-Identifier: Apache-2.0
 */

package io.chaldeaprjkt.gamespace.performance;

import java.util.Arrays;
import java.util.concurrent.CopyOnWriteArrayList;
import lineageos.performance.PerformanceCapability;
import lineageos.performance.PerformanceProfile;
import lineageos.performance.PerformanceRequest;
import lineageos.performance.PerformanceRequestResult;
import lineageos.performance.PerformanceState;

/** Presentation client for the typed Lineage performance-policy owner. */
public final class PerformancePolicyClient {
  public interface StateListener {
    void onStateChanged(PerformanceState state);
  }

  public interface Owner {
    long getGeneration();

    PerformanceCapability getCapability(int capability);

    PerformanceState getState(int capability);

    boolean subscribe(StateListener listener);

    boolean unsubscribe();

    PerformanceRequestResult acquire(PerformanceRequest request);

    PerformanceRequestResult update(PerformanceRequest request);

    PerformanceRequestResult release(long generation, String correlationId);
  }

  public interface Listener {
    void onSnapshotChanged(Snapshot snapshot);
  }

  public interface CorrelationFactory {
    String create(String targetPackage);
  }

  public static final class Snapshot {
    private final boolean mVisible;
    private final int[] mSupportedProfiles;
    private final int mRequestedProfile;
    private final int mEffectiveProfile;
    private final int mReason;
    private final long mGeneration;
    private final String mCorrelationId;
    private final long mRevision;
    private final int mResultStatus;

    private Snapshot(
        boolean visible,
        int[] supportedProfiles,
        int requestedProfile,
        int effectiveProfile,
        int reason,
        long generation,
        String correlationId,
        long revision,
        int resultStatus) {
      mVisible = visible;
      mSupportedProfiles = supportedProfiles.clone();
      mRequestedProfile = requestedProfile;
      mEffectiveProfile = effectiveProfile;
      mReason = reason;
      mGeneration = generation;
      mCorrelationId = correlationId;
      mRevision = revision;
      mResultStatus = resultStatus;
    }

    public boolean isVisible() {
      return mVisible;
    }

    public int[] getSupportedProfiles() {
      return mSupportedProfiles.clone();
    }

    public int getRequestedProfile() {
      return mRequestedProfile;
    }

    public int getEffectiveProfile() {
      return mEffectiveProfile;
    }

    public int getReason() {
      return mReason;
    }

    public long getGeneration() {
      return mGeneration;
    }

    public String getCorrelationId() {
      return mCorrelationId;
    }

    public long getRevision() {
      return mRevision;
    }

    public int getResultStatus() {
      return mResultStatus;
    }
  }

  private final Owner mOwner;
  private final int mUserId;
  private final String mRequesterPackage;
  private final CorrelationFactory mCorrelationFactory;
  private final CopyOnWriteArrayList<Listener> mListeners = new CopyOnWriteArrayList<>();

  private PerformanceCapability mCapability;
  private PerformanceState mState;
  private int[] mSupportedProfiles = new int[0];
  private boolean mVisible;
  private boolean mSubscribed;
  private long mLeaseGeneration;
  private String mLeaseCorrelation;
  private int mResultStatus = PerformanceRequestResult.NO_LEASE;

  public PerformancePolicyClient(
      Owner owner, int userId, String requesterPackage, CorrelationFactory correlationFactory) {
    mOwner = owner;
    mUserId = userId;
    mRequesterPackage = requesterPackage;
    mCorrelationFactory = correlationFactory;
    refreshCapability();
  }

  public synchronized void refreshCapability() {
    mCapability = mOwner.getCapability(PerformanceCapability.GAME_PROFILE);
    mSupportedProfiles = knownProfiles(mCapability.getSupportedProfiles());
    mVisible =
        mCapability.getCapability() == PerformanceCapability.GAME_PROFILE
            && mCapability.isReadable()
            && mCapability.isWritable()
            && mCapability.isRestorable()
            && mSupportedProfiles.length > 0;
    mState = mOwner.getState(PerformanceCapability.GAME_PROFILE);
    notifyListeners();
  }

  public void addListener(Listener listener) {
    mListeners.add(listener);
    listener.onSnapshotChanged(getSnapshot());
  }

  public void removeListener(Listener listener) {
    mListeners.remove(listener);
  }

  public synchronized Snapshot getSnapshot() {
    return new Snapshot(
        mVisible,
        mSupportedProfiles,
        mState.getRequestedProfile(),
        mState.getEffectiveProfile(),
        mState.getReason(),
        mState.getGeneration(),
        mState.getCorrelationId(),
        mState.getRevision(),
        mResultStatus);
  }

  public synchronized boolean startLease(String targetPackage, int profile) {
    refreshCapability();
    if (!mVisible || !supports(profile)) {
      mResultStatus = PerformanceRequestResult.UNSUPPORTED_PROFILE;
      notifyListeners();
      return false;
    }
    if (!mSubscribed && !mOwner.subscribe(this::acceptEvent)) {
      mResultStatus = PerformanceRequestResult.BACKEND_UNAVAILABLE;
      notifyListeners();
      return false;
    }
    mSubscribed = true;
    mLeaseGeneration = mOwner.getGeneration();
    mLeaseCorrelation = mCorrelationFactory.create(targetPackage);
    PerformanceRequestResult result = mOwner.acquire(request(profile));
    acceptResult(result);
    if (result.getStatus() != PerformanceRequestResult.APPLIED) {
      mLeaseCorrelation = null;
    }
    return result.getStatus() == PerformanceRequestResult.APPLIED;
  }

  public synchronized boolean updateProfile(int profile) {
    if (mLeaseCorrelation == null || !mVisible || !supports(profile)) {
      mResultStatus = PerformanceRequestResult.UNSUPPORTED_PROFILE;
      notifyListeners();
      return false;
    }
    PerformanceRequestResult result = mOwner.update(request(profile));
    acceptResult(result);
    return result.getStatus() == PerformanceRequestResult.APPLIED;
  }

  public synchronized boolean closeLease() {
    if (mLeaseCorrelation == null) {
      if (mSubscribed) {
        mOwner.unsubscribe();
        mSubscribed = false;
      }
      mResultStatus = PerformanceRequestResult.NO_LEASE;
      notifyListeners();
      return false;
    }
    PerformanceRequestResult result = mOwner.release(mLeaseGeneration, mLeaseCorrelation);
    acceptResult(result);
    mLeaseCorrelation = null;
    if (mSubscribed) {
      mOwner.unsubscribe();
      mSubscribed = false;
    }
    return result.getStatus() == PerformanceRequestResult.APPLIED;
  }

  private PerformanceRequest request(int profile) {
    return new PerformanceRequest(
        mUserId,
        mRequesterPackage,
        PerformanceCapability.GAME_PROFILE,
        profile,
        mLeaseGeneration,
        mLeaseCorrelation);
  }

  private synchronized void acceptEvent(PerformanceState state) {
    if (state.getCapability() != PerformanceCapability.GAME_PROFILE
        || state.getRevision() < mState.getRevision()) {
      return;
    }
    mState = state;
    notifyListeners();
  }

  private void acceptResult(PerformanceRequestResult result) {
    mResultStatus = result.getStatus();
    PerformanceState state = result.getState();
    if (state != null
        && state.getCapability() == PerformanceCapability.GAME_PROFILE
        && state.getRevision() >= mState.getRevision()) {
      mState = state;
    }
    notifyListeners();
  }

  private boolean supports(int profile) {
    for (int supported : mSupportedProfiles) {
      if (supported == profile) {
        return true;
      }
    }
    return false;
  }

  private static int[] knownProfiles(int[] profiles) {
    return Arrays.stream(profiles)
        .filter(PerformancePolicyClient::isKnownProfile)
        .distinct()
        .toArray();
  }

  public static boolean isKnownProfile(int profile) {
    return profile == PerformanceProfile.STANDARD
        || profile == PerformanceProfile.PERFORMANCE
        || profile == PerformanceProfile.BATTERY;
  }

  private void notifyListeners() {
    Snapshot snapshot = getSnapshot();
    for (Listener listener : mListeners) {
      listener.onSnapshotChanged(snapshot);
    }
  }
}

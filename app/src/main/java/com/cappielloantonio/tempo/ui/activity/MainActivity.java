package com.cappielloantonio.tempo.ui.activity;

import android.content.Context;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.BuildConfig;
import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.broadcast.receiver.ConnectivityStatusBroadcastReceiver;
import com.cappielloantonio.tempo.databinding.ActivityMainBinding;
import com.cappielloantonio.tempo.service.CassetteSyncEngine;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.ui.activity.base.BaseActivity;
import com.cappielloantonio.tempo.ui.dialog.ConnectionAlertDialog;
import com.cappielloantonio.tempo.ui.dialog.ServerUnreachableDialog;
import com.cappielloantonio.tempo.ui.fragment.PlayerBottomSheetFragment;
import com.cappielloantonio.tempo.util.Cassette;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.MainViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import androidx.activity.OnBackPressedCallback;
import com.cappielloantonio.tempo.util.CassetteInsets;
import com.google.android.material.color.DynamicColors;
import com.google.common.util.concurrent.MoreExecutors;

import java.util.Objects;
import java.util.concurrent.ExecutionException;

@UnstableApi
public class MainActivity extends BaseActivity {
    private static final String TAG = "MainActivityLogs";

    public ActivityMainBinding bind;
    private MainViewModel mainViewModel;

    private FragmentManager fragmentManager;
    private NavHostFragment navHostFragment;
    private BottomNavigationView bottomNavigationView;
    public NavController navController;
    private BottomSheetBehavior bottomSheetBehavior;

    ConnectivityStatusBroadcastReceiver connectivityStatusBroadcastReceiver;

    // cassette: foreground intent polling (iOS cadence — once on foreground,
    // then every 30s while the app is up; each pass is cheap and idempotent).
    private final Handler cassetteSyncHandler = new Handler();
    private final Runnable cassetteSyncTick = new Runnable() {
        @Override
        public void run() {
            CassetteSyncEngine.kick(MainActivity.this);
            cassetteSyncHandler.postDelayed(this, 30_000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // cassette: NO Material You dynamic color — it re-themes the whole app
        // from the device wallpaper at runtime, stomping the brand palette
        // (the "washed out" gray-blue cards/buttons). Cassette IS the theme:
        // the account's cross-device skin (users.theme_id, via pairing) picks
        // the accent overlay instead.
        // cassette: account skins are off on Android until the desktop app has
        // them (founder call, 2026-11-09). The accent is Cassette's own, and
        // orange marks only live state.
        refreshCassetteAccount();

        super.onCreate(savedInstanceState);

        bind = ActivityMainBinding.inflate(getLayoutInflater());
        View view = bind.getRoot();
        setContentView(view);
        CassetteInsets.keepClearOfBars(this);

        mainViewModel = new ViewModelProvider(this).get(MainViewModel.class);

        connectivityStatusBroadcastReceiver = new ConnectivityStatusBroadcastReceiver(this);
        connectivityStatusReceiverManager(true);

        init();
        observeCassetteSignedOut();
        checkConnectionType();
        getOpenSubsonicExtensions();
        checkTempoUpdate();
    }

    @Override
    protected void onStart() {
        super.onStart();
        initService();
    }

    // cassette (BUG-946): when the cloud refuses this phone's sign-in, say so once
    // and offer Sign In, instead of sync quietly stopping for good.
    private boolean cassetteSignedOutShown = false;

    private void observeCassetteSignedOut() {
        com.cappielloantonio.tempo.util.CassetteSession.signedOutByCloud().observe(this, refused -> {
            if (!Boolean.TRUE.equals(refused) || cassetteSignedOutShown) return;
            cassetteSignedOutShown = true;
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.cassette_signed_out_title)
                    .setMessage(R.string.cassette_signed_out_message)
                    .setCancelable(false)
                    .setPositiveButton(R.string.cassette_signed_out_sign_in, (d, w) ->
                            com.cappielloantonio.tempo.util.CassetteSession.signOut(this, false, () -> {
                                cassetteSignedOutShown = false;
                                quit();
                            }))
                    .show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // cassette: a phone signed in before its account had a computer asks for it on every return
        com.cappielloantonio.tempo.util.CassetteComputerLogin.connectIfReady(this::restartForComputer);
        pingServer();
        // cassette (BUG-79): a sync paused at Android's background limit picks up again now
        // (when the phone has room, the sync check's own floor) and the "Sync paused" notice goes
        com.cappielloantonio.tempo.service.DownloaderService.clearPausedNotice(this);
        com.cappielloantonio.tempo.service.CassetteSyncEngine.resumeQueueIfRoom(this);
        cassetteSyncHandler.post(cassetteSyncTick);
        // cassette play spine (Phase B): pull other-surface plays once per
        // foreground so "recently played" reflects the whole account.
        com.cappielloantonio.tempo.util.CassettePlayPull.pullAsync();
    }

    @Override
    protected void onPause() {
        super.onPause();
        cassetteSyncHandler.removeCallbacks(cassetteSyncTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        connectivityStatusReceiverManager(false);
        bind = null;
    }

    // cassette: on the queue, Back goes to the player first; on the player, it closes it. A callback, not
    // onBackPressed: an app that targets Android 16 never gets onBackPressed there (predictive back).
    // Enabled only while the player is open, and added again each time it opens, because the newest
    // callback answers first: the open player outranks a screen's own Back (Settings, Downloads).
    private final OnBackPressedCallback playerBack = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            PlayerBottomSheetFragment player = (PlayerBottomSheetFragment) getSupportFragmentManager().findFragmentByTag("PlayerBottomSheet");
            if (player != null && player.backFromQueue()) return;
            collapseBottomSheetDelayed();
        }
    };

    private void playerBackFollows(int state) {
        boolean open = state == BottomSheetBehavior.STATE_EXPANDED;
        if (open && !playerBack.isEnabled()) {
            playerBack.remove();
            getOnBackPressedDispatcher().addCallback(this, playerBack);
        }
        playerBack.setEnabled(open);
    }

    public void init() {
        fragmentManager = getSupportFragmentManager();

        initBottomSheet();
        initNavigation();

        if (Preferences.getPassword() != null || (Preferences.getToken() != null && Preferences.getSalt() != null)) {
            goFromLogin();
        } else {
            goToLogin();
        }
    }

    // BOTTOM SHEET/NAVIGATION
    private void initBottomSheet() {
        bottomSheetBehavior = BottomSheetBehavior.from(findViewById(R.id.player_bottom_sheet));
        bottomSheetBehavior.addBottomSheetCallback(bottomSheetCallback);
        fragmentManager.beginTransaction().replace(R.id.player_bottom_sheet, new PlayerBottomSheetFragment(), "PlayerBottomSheet").commit();

        checkBottomSheetAfterStateChanged();
    }

    public void setBottomSheetInPeek(Boolean isVisible) {
        if (isVisible) {
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
        } else {
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        }
    }

    public void setBottomSheetVisibility(boolean visibility) {
        if (visibility) {
            findViewById(R.id.player_bottom_sheet).setVisibility(View.VISIBLE);
        } else {
            findViewById(R.id.player_bottom_sheet).setVisibility(View.GONE);
        }
    }

    private void checkBottomSheetAfterStateChanged() {
        final Handler handler = new Handler();
        final Runnable runnable = () -> setBottomSheetInPeek(mainViewModel.isQueueLoaded());
        handler.postDelayed(runnable, 100);
    }

    public void collapseBottomSheetDelayed() {
        final Handler handler = new Handler();
        final Runnable runnable = () -> bottomSheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
        handler.postDelayed(runnable, 100);
    }

    public void expandBottomSheet() {
        bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    public void setBottomSheetDraggableState(Boolean isDraggable) {
        bottomSheetBehavior.setDraggable(isDraggable);
    }

    private final BottomSheetBehavior.BottomSheetCallback bottomSheetCallback =
            new BottomSheetBehavior.BottomSheetCallback() {
                int navigationHeight;

                @Override
                public void onStateChanged(@NonNull View view, int state) {
                    PlayerBottomSheetFragment playerBottomSheetFragment = (PlayerBottomSheetFragment) getSupportFragmentManager().findFragmentByTag("PlayerBottomSheet");
                    playerBackFollows(state);

                    switch (state) {
                        case BottomSheetBehavior.STATE_HIDDEN:
                            resetMusicSession();
                            break;
                        case BottomSheetBehavior.STATE_COLLAPSED:
                            if (playerBottomSheetFragment != null)
                                playerBottomSheetFragment.goBackToFirstPage();
                            break;
                        case BottomSheetBehavior.STATE_SETTLING:
                        case BottomSheetBehavior.STATE_EXPANDED:
                        case BottomSheetBehavior.STATE_DRAGGING:
                        case BottomSheetBehavior.STATE_HALF_EXPANDED:
                            break;
                    }
                }

                @Override
                public void onSlide(@NonNull View view, float slideOffset) {
                    animateBottomSheet(slideOffset);
                    animateBottomNavigation(slideOffset, navigationHeight);
                }
            };

    private void animateBottomSheet(float slideOffset) {
        PlayerBottomSheetFragment playerBottomSheetFragment = (PlayerBottomSheetFragment) getSupportFragmentManager().findFragmentByTag("PlayerBottomSheet");
        if (playerBottomSheetFragment != null) {
            float condensedSlideOffset = Math.max(0.0f, Math.min(0.2f, slideOffset - 0.2f)) / 0.2f;
            playerBottomSheetFragment.getPlayerHeader().setAlpha(1 - condensedSlideOffset);
            playerBottomSheetFragment.getPlayerHeader().setVisibility(condensedSlideOffset > 0.99 ? View.GONE : View.VISIBLE);
        }
    }

    private void animateBottomNavigation(float slideOffset, int navigationHeight) {
        if (slideOffset < 0) return;

        if (navigationHeight == 0) {
            navigationHeight = bind.bottomNavigation.getHeight();
        }

        float slideY = navigationHeight - navigationHeight * (1 - slideOffset);

        bind.bottomNavigation.setTranslationY(slideY);
    }

    private void initNavigation() {
        bottomNavigationView = findViewById(R.id.bottom_navigation);
        navHostFragment = (NavHostFragment) fragmentManager.findFragmentById(R.id.nav_host_fragment);
        navController = Objects.requireNonNull(navHostFragment).getNavController();

        /*
         * In questo modo intercetto il cambio schermata tramite navbar e se il bottom sheet è aperto,
         * lo chiudo
         */
        navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
            if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_EXPANDED && (
                    destination.getId() == R.id.homeFragment ||
                            destination.getId() == R.id.libraryFragment ||
                            destination.getId() == R.id.downloadFragment)
            ) {
                bottomSheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
            }
        });

        NavigationUI.setupWithNavController(bottomNavigationView, navController);
    }

    /**
     * round 7b (the founder, 12-07): Saved lives in the Library tab, so the player's bookmark, long-pressed, lands
     * there, as the iPhone's player does (closePopupPlayerAndDisplayInLibraryTab): Library's tab, then Saved on top of
     * Library itself. Already on Saved, it stays.
     */
    public void openSavedInLibrary() {
        androidx.navigation.NavDestination at = navController.getCurrentDestination();
        if (at != null && at.getId() == R.id.savedFragment) return;
        if (bottomNavigationView.getSelectedItemId() != R.id.libraryFragment) {
            bottomNavigationView.setSelectedItemId(R.id.libraryFragment);
        } else {
            navController.popBackStack(R.id.libraryFragment, false);
        }
        navController.navigate(R.id.savedFragment);
    }

    public void setBottomNavigationBarVisibility(boolean visibility) {
        if (visibility) {
            bottomNavigationView.setVisibility(View.VISIBLE);
        } else {
            bottomNavigationView.setVisibility(View.GONE);
        }
    }

    /**
     * cassette: refresh the account-side config (skin, hub drift) using the
     * stored pairing token. Best-effort and silent — a changed skin applies on
     * the next launch, so there's no mid-session re-theme jank.
     */
    /** The account's computer arrived (the stand-in is gone): start again on it, as after sign-in. */
    public void restartForComputer() {
        android.content.Intent intent = new android.content.Intent(this, MainActivity.class);
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void refreshCassetteAccount() {
        String token = Preferences.getCassetteBearerToken();
        if (token == null || token.isEmpty()) return;

        new Thread(() -> {
            try {
                Cassette.PlayerConfig config = Cassette.fetchPlayerConfig(token);
                if (config.themeId != null) Preferences.setCassetteThemeId(config.themeId);
                // a new key for the computer reaches the phone here (security design rule 2); it
                // applies only to requests to the computer the cloud names
                com.cappielloantonio.tempo.util.CassetteHubTrust.record(config);
            } catch (Exception ignored) {
                // Offline or cloud unreachable — the cached skin stands.
            }
        }).start();
    }

    private void initService() {
        MediaManager.check(getMediaBrowserListenableFuture());

        getMediaBrowserListenableFuture().addListener(() -> {
            try {
                androidx.media3.session.MediaBrowser browser = getMediaBrowserListenableFuture().get();
                browser.addListener(new Player.Listener() {
                    @Override
                    public void onIsPlayingChanged(boolean isPlaying) {
                        if (isPlaying && bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_HIDDEN) {
                            setBottomSheetInPeek(true);
                        }
                        publishNowPlaying();
                    }

                    // cassette: the album page and every track row read from
                    // here, so the app can show what is sounding rather than
                    // leaving that knowledge inside the player screen.
                    @Override
                    public void onMediaItemTransition(@androidx.annotation.Nullable androidx.media3.common.MediaItem item, int reason) {
                        publishNowPlaying();
                    }
                });
                publishNowPlaying();
            } catch (ExecutionException | InterruptedException e) {
                e.printStackTrace();
            }
        }, MoreExecutors.directExecutor());
    }

    /** cassette: mirror the player's current track into the app-wide signal. */
    private void publishNowPlaying() {
        try {
            androidx.media3.session.MediaBrowser browser = getMediaBrowserListenableFuture().get();
            androidx.media3.common.MediaItem item = browser.getCurrentMediaItem();
            com.cappielloantonio.tempo.util.CassetteNowPlaying.publish(
                    item != null ? item.mediaId : null, browser.isPlaying());
        } catch (Exception e) {
            // Browser not ready or already released — the next callback re-publishes.
        }
    }

    private void goToLogin() {
        bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        setBottomNavigationBarVisibility(false);
        setBottomSheetVisibility(false);

        if (Objects.requireNonNull(navController.getCurrentDestination()).getId() == R.id.landingFragment) {
            navController.navigate(R.id.action_landingFragment_to_loginFragment);
        } else if (Objects.requireNonNull(navController.getCurrentDestination()).getId() == R.id.settingsFragment) {
            navController.navigate(R.id.action_settingsFragment_to_loginFragment);
        } else if (Objects.requireNonNull(navController.getCurrentDestination()).getId() == R.id.homeFragment) {
            navController.navigate(R.id.action_homeFragment_to_loginFragment);
        }
    }

    private void goToHome() {
        bottomNavigationView.setVisibility(View.VISIBLE);

        if (Objects.requireNonNull(navController.getCurrentDestination()).getId() == R.id.landingFragment) {
            navController.navigate(R.id.action_landingFragment_to_homeFragment);
        } else if (Objects.requireNonNull(navController.getCurrentDestination()).getId() == R.id.loginFragment) {
            navController.navigate(R.id.action_loginFragment_to_homeFragment);
        }
    }

    public void goFromLogin() {
        setBottomSheetInPeek(mainViewModel.isQueueLoaded());
        goToHome();
    }

    public void quit() {
        resetUserSession();
        resetMusicSession();
        resetViewModel();
        goToLogin();
    }

    private void resetUserSession() {
        Preferences.setServerId(null);
        Preferences.setSalt(null);
        Preferences.setToken(null);
        Preferences.setPassword(null);
        Preferences.setServer(null);
        Preferences.setLocalAddress(null);
        Preferences.setUser(null);

        // TODO Enter all settings to be reset
        Preferences.setOpenSubsonic(false);
        Preferences.setPlaybackSpeed(Constants.MEDIA_PLAYBACK_SPEED_100);
        Preferences.setSkipSilenceMode(false);
        Preferences.setDataSavingMode(false);
        Preferences.setStarredSyncEnabled(false);
    }

    private void resetMusicSession() {
        MediaManager.reset(getMediaBrowserListenableFuture());
    }

    private void hideMusicSession() {
        MediaManager.hide(getMediaBrowserListenableFuture());
    }

    private void resetViewModel() {
        this.getViewModelStore().clear();
    }

    // CONNECTION
    private void connectivityStatusReceiverManager(boolean isActive) {
        if (isActive) {
            IntentFilter filter = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
            registerReceiver(connectivityStatusBroadcastReceiver, filter);
        } else {
            unregisterReceiver(connectivityStatusBroadcastReceiver);
        }
    }

    private void pingServer() {
        if (Preferences.getToken() == null) return;

        if (Preferences.isInUseServerAddressLocal()) {
            mainViewModel.ping().observe(this, subsonicResponse -> {
                if (subsonicResponse == null) {
                    Preferences.setServerSwitchableTimer();
                    Preferences.switchInUseServerAddress();
                    App.refreshSubsonicClient();
                    pingServer();
                } else {
                    Preferences.setOpenSubsonic(subsonicResponse.getOpenSubsonic() != null && subsonicResponse.getOpenSubsonic());
                }
            });
        } else {
            if (Preferences.isServerSwitchable()) {
                Preferences.setServerSwitchableTimer();
                Preferences.switchInUseServerAddress();
                App.refreshSubsonicClient();
                pingServer();
            } else {
                mainViewModel.ping().observe(this, subsonicResponse -> {
                    if (subsonicResponse == null) {
                        // cassette: offline-first is a local player — a parked/
                        // unreachable hub is normal, not an error to nag about.
                        // The sync engine handles reachability (parking
                        // downloads); browse + playback never touch the hub.
                        if (Preferences.showServerUnreachableDialog() && !Preferences.isOfflineFirst()) {
                            ServerUnreachableDialog dialog = new ServerUnreachableDialog();
                            dialog.show(getSupportFragmentManager(), null);
                        }
                    } else {
                        Preferences.setOpenSubsonic(subsonicResponse.getOpenSubsonic() != null && subsonicResponse.getOpenSubsonic());
                    }
                });
            }
        }
    }

    private void getOpenSubsonicExtensions() {
        if (Preferences.getToken() != null) {
            mainViewModel.getOpenSubsonicExtensions().observe(this, openSubsonicExtensions -> {
                if (openSubsonicExtensions != null) {
                    Preferences.setOpenSubsonicExtensions(openSubsonicExtensions);
                }
            });
        }
    }

    private void checkTempoUpdate() {
        // cassette: disabled. This is stock Tempo's GitHub release check — it
        // pops a "new version on GitHub / Support me" dialog pointing at the
        // upstream project, a branding leak. Cassette isn't distributed through
        // Tempo's releases, so there's nothing to check.
    }

    private void checkConnectionType() {
        if (Preferences.isWifiOnly()) {
            ConnectivityManager connectivityManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo networkInfo = connectivityManager.getActiveNetworkInfo();

            if (networkInfo != null && networkInfo.getType() != ConnectivityManager.TYPE_WIFI) {
                ConnectionAlertDialog dialog = new ConnectionAlertDialog();
                dialog.show(getSupportFragmentManager(), null);
            }
        }
    }
}
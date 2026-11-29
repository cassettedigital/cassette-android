package com.cappielloantonio.tempo.ui.fragment.bottomsheetdialog;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.SessionToken;
import androidx.navigation.fragment.NavHostFragment;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.glide.CustomGlideRequest;
import com.cappielloantonio.tempo.interfaces.MediaCallback;
import com.cappielloantonio.tempo.model.Download;
import com.cappielloantonio.tempo.repository.AlbumRepository;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.service.MediaService;
import com.cappielloantonio.tempo.subsonic.models.AlbumID3;
import com.cappielloantonio.tempo.subsonic.models.Child;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.DownloadUtil;
import com.cappielloantonio.tempo.util.MappingUtil;
import com.cappielloantonio.tempo.util.MusicUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.AlbumBottomSheetViewModel;
import com.cappielloantonio.tempo.viewmodel.HomeViewModel;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.snackbar.Snackbar;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@UnstableApi
public class AlbumBottomSheetDialog extends BottomSheetDialogFragment implements View.OnClickListener {
    private HomeViewModel homeViewModel;
    private AlbumBottomSheetViewModel albumBottomSheetViewModel;
    private AlbumID3 album;

    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        // one sheet for a record's actions (sheet_record_actions; PXL-09, PXL-V04, design wave 6 stop 5)
        View view = inflater.inflate(R.layout.sheet_record_actions, container, false);

        album = this.requireArguments().getParcelable(Constants.ALBUM_OBJECT);

        homeViewModel = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);
        albumBottomSheetViewModel = new ViewModelProvider(requireActivity()).get(AlbumBottomSheetViewModel.class);
        albumBottomSheetViewModel.setAlbum(album);

        init(view);

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();

        initializeMediaBrowser();
    }

    @Override
    public void onStop() {
        releaseMediaBrowser();
        super.onStop();
    }

    private void init(View view) {
        ImageView coverAlbum = com.cappielloantonio.tempo.util.CassetteRecordSheet.head(view,
                albumBottomSheetViewModel.getAlbum().getName(), albumBottomSheetViewModel.getAlbum().getArtist(), false);
        CustomGlideRequest.Builder
                .from(requireContext(), albumBottomSheetViewModel.getAlbum().getCoverArtId(), CustomGlideRequest.ResourceType.Album)
                .build()
                .into(coverAlbum);

        // Play and Shuffle away from the album's own page (its keys already play it); Play used to be missing
        com.cappielloantonio.tempo.util.CassetteRecordSheet.playRows(view, getArguments());
        view.findViewById(R.id.record_sheet_play).setOnClickListener(v -> {
            new AlbumRepository().getAlbumTracks(album.getId()).observe(getViewLifecycleOwner(), songs -> {
                MediaManager.startQueue(mediaBrowserListenableFuture, songs, 0);
                ((MainActivity) requireActivity()).setBottomSheetInPeek(true);
                dismissBottomSheet();
            });
        });

        TextView playRandom = view.findViewById(R.id.record_sheet_shuffle);
        playRandom.setOnClickListener(v -> {
            AlbumRepository albumRepository = new AlbumRepository();
            albumRepository.getAlbumTracks(album.getId()).observe(getViewLifecycleOwner(), songs -> {
                Collections.shuffle(songs);

                MediaManager.startQueue(mediaBrowserListenableFuture, songs, 0);
                ((MainActivity) requireActivity()).setBottomSheetInPeek(true);

                dismissBottomSheet();
            });
        });

        TextView playNext = view.findViewById(R.id.record_sheet_play_next);
        playNext.setOnClickListener(v -> albumBottomSheetViewModel.getAlbumTracks().observe(getViewLifecycleOwner(), songs -> {
            MediaManager.enqueue(mediaBrowserListenableFuture, songs, true);
            ((MainActivity) requireActivity()).setBottomSheetInPeek(true);

            dismissBottomSheet();
        }));

        TextView addToQueue = view.findViewById(R.id.record_sheet_add_to_queue);
        addToQueue.setOnClickListener(v -> albumBottomSheetViewModel.getAlbumTracks().observe(getViewLifecycleOwner(), songs -> {
            MediaManager.enqueue(mediaBrowserListenableFuture, songs, false);
            ((MainActivity) requireActivity()).setBottomSheetInPeek(true);

            dismissBottomSheet();
        }));

        // cassette: manual download is a STREAMING-mode affordance only. In
        // offline-first (the default), everything you own is already on the
        // phone via account sync, so "download all" / "remove all" mean nothing
        // and are hidden. When the account is in Server Mode (streaming), the
        // phone does not auto-mirror, so manual download becomes real again.
        TextView downloadAll = view.findViewById(R.id.record_sheet_download);
        TextView removeAll = view.findViewById(R.id.record_sheet_remove);
        boolean streaming = com.cappielloantonio.tempo.util.Preferences.isServerMode();
        if (!streaming) {
            downloadAll.setVisibility(View.GONE);
            // cassette: Remove from this phone (iPhone 41f7d64f). The files go now,
            // and the cloud keeps the album off this phone so the next sync does
            // not bring it straight back. It stays on the computer.
            removeAll.setVisibility(View.VISIBLE);
            removeAll.setText(R.string.cassette_remove_from_phone);
            removeAll.setOnClickListener(v -> confirmRemoveFromPhone());
        } else {
            downloadAll.setVisibility(View.VISIBLE);
            removeAll.setText(R.string.album_bottom_sheet_remove_all);
            albumBottomSheetViewModel.getAlbumTracks().observe(getViewLifecycleOwner(), songs -> {
                List<MediaItem> mediaItems = MappingUtil.mapDownloads(songs);
                List<Download> downloads = songs.stream().map(Download::new).collect(Collectors.toList());

                downloadAll.setOnClickListener(v -> {
                    DownloadUtil.getDownloadTracker(requireContext()).download(mediaItems, downloads);
                    dismissBottomSheet();
                });
            });

            albumBottomSheetViewModel.getAlbumTracks().observe(getViewLifecycleOwner(), songs -> {
                List<MediaItem> mediaItems = MappingUtil.mapDownloads(songs);
                List<Download> downloads = songs.stream().map(Download::new).collect(Collectors.toList());

                removeAll.setOnClickListener(v -> {
                    DownloadUtil.getDownloadTracker(requireContext()).remove(mediaItems, downloads);
                    dismissBottomSheet();
                });
            });

            initDownloadUI(removeAll);
        }

        TextView goToArtist = view.findViewById(R.id.record_sheet_go_to_artist);
        // not from the artist's own page, which is right behind the sheet
        boolean onArtistPage = getArguments() != null
                && getArguments().getBoolean(com.cappielloantonio.tempo.util.CassetteRecordSheet.ON_ARTIST_PAGE, false);
        goToArtist.setVisibility(onArtistPage ? View.GONE : View.VISIBLE);
        goToArtist.setOnClickListener(v -> albumBottomSheetViewModel.getArtist().observe(getViewLifecycleOwner(), artist -> {
            if (artist != null) {
                Bundle bundle = new Bundle();
                bundle.putParcelable(Constants.ARTIST_OBJECT, artist);
                NavHostFragment.findNavController(this).navigate(R.id.artistPageFragment, bundle);
            } else {
                Toast.makeText(requireContext(), getString(R.string.album_error_retrieving_artist), Toast.LENGTH_SHORT).show();
            }

            dismissBottomSheet();
        }));

        TextView share = view.findViewById(R.id.record_sheet_share);
        share.setOnClickListener(v -> albumBottomSheetViewModel.shareAlbum().observe(getViewLifecycleOwner(), sharedAlbum -> {
            if (sharedAlbum != null) {
                ClipboardManager clipboardManager = (ClipboardManager) requireActivity().getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clipData = ClipData.newPlainText(getString(R.string.app_name), sharedAlbum.getUrl());
                clipboardManager.setPrimaryClip(clipData);
                refreshShares();
                dismissBottomSheet();
            } else {
                Toast.makeText(requireContext(), getString(R.string.share_unsupported_error), Toast.LENGTH_SHORT).show();
                dismissBottomSheet();
            }
        }));

        share.setVisibility(Preferences.isSharingEnabled() ? View.VISIBLE : View.GONE);
    }

    private void confirmRemoveFromPhone() {
        com.cappielloantonio.tempo.subsonic.models.AlbumID3 album = albumBottomSheetViewModel.getAlbum();
        if (album == null || album.getId() == null) return;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.cassette_remove_title, album.getName()))
                .setMessage(R.string.cassette_remove_message)
                .setPositiveButton(R.string.cassette_sign_out_remove, (d, w) -> removeFromPhone(album.getId()))
                .setNegativeButton(R.string.cassette_cancel, null)
                .show();
    }

    private void removeFromPhone(String albumId) {
        com.cappielloantonio.tempo.util.CassetteOnPhone.removeAlbum(requireContext(), albumId, null);
        dismissBottomSheet();
    }

    @Override
    public void onClick(View v) {
        dismissBottomSheet();
    }

    private void dismissBottomSheet() {
        dismiss();
    }

    private void initDownloadUI(TextView removeAll) {
        albumBottomSheetViewModel.getAlbumTracks().observe(getViewLifecycleOwner(), songs -> {
            List<MediaItem> mediaItems = MappingUtil.mapDownloads(songs);

            if (DownloadUtil.getDownloadTracker(requireContext()).areDownloaded(mediaItems)) {
                removeAll.setVisibility(View.VISIBLE);
            }
        });
    }

    private void initializeMediaBrowser() {
        mediaBrowserListenableFuture = new MediaBrowser.Builder(requireContext(), new SessionToken(requireContext(), new ComponentName(requireContext(), MediaService.class))).buildAsync();
    }

    private void releaseMediaBrowser() {
        MediaBrowser.releaseFuture(mediaBrowserListenableFuture);
    }

    private void refreshShares() {
        homeViewModel.refreshShares(requireActivity());
    }
}
package studio.sonylut.android

/** Start each new selection from defaults; color spaces describe the LUT's format. */
internal fun SavedSession.forSelection(asset: SavedAsset): SavedSession = when (asset.kind) {
    AssetKind.PHOTO -> if (photoId == asset.id) this else SavedSession(
        photoId = asset.id, lutId = lutId, input = input, output = output, pipelineVersion = pipelineVersion
    )
    AssetKind.LUT -> if (lutId == asset.id) this else SavedSession(
        photoId = photoId, lutId = asset.id, input = asset.input, output = asset.output, pipelineVersion = pipelineVersion
    )
}

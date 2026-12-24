(function() {
    // Taken before any page script runs: a page can replace window.OPDHost later, but not this copy.
    // Getter fills in the token; calls that change app state are refused without it.
    var opdBridge = window.OPDHost;
    var opdToken = '__OPD_BRIDGE_TOKEN__';
    if (window.__opdMdmBridge && window.__opdMdmBridge.runtime && window.__opdMdmBridge.runtime.id === "opd_bridge") return;

    var runtimeShim = {
        id: "opd_bridge",
        getManifest: function() {
            return { version: "2.0.0", browser_specific_settings: { safari: true } };
        },
        sendMessage: function(message) {
            return new Promise(function(resolve) {
                try {
                    if (message && message.type === 'link') {
                        var ua = navigator.userActivation;
                        if (!ua || !ua.isActive) {
                            resolve({ taken: false });
                            return;
                        }
                    }
                    if (opdBridge && opdBridge.onExtensionMessage) {
                        var rawReply = opdBridge.onExtensionMessage(opdToken, JSON.stringify(message));
                        if (rawReply) {
                            try {
                                resolve(JSON.parse(rawReply));
                                return;
                            } catch (_) {}
                        }
                    }
                    if (message && message.type === 'panel') {
                        resolve({ on: true, videoLookup: true });
                    } else {
                        resolve({ ok: true });
                    }
                } catch (err) {
                    resolve({ ok: false, error: String(err) });
                }
            });
        }
    };

    var storageListeners = [];
    var storageShim = {
        local: {
            get: function() {
                return new Promise(function(resolve) {
                    var rules = {
                        capture: true,
                        types: "00* 3DM 3DS 3GP 3MF 7Z AAB AAC ABC ACE AFDESIGN AFPHOTO AI AIF AIFF APE APK APKM APKS APPIMAGE APPX APPXBUNDLE ARJ ARROW ARW ASF AU AVI AVRO AZW AZW3 BAK BAM BIN BLEND BZ BZ2 C4D CAB CAF CBR CBZ CCD CHD CKPT CPIO CR2 CR3 CRAM CSO DAE DAT DCM DDS DEB DFF DIVX DJVU DMG DNG DOC DOCX DSF DWG DXF EPS EPUB EXE EXR F3D F4V FASTA FASTQ FB2 FBX FEATHER FIG FITS FLAC FLATPAK FQ GCODE GCZ GEM GGML GGUF GLB GLTF GPKG GRIB GRIB2 GZ GZIP H5 HDF5 HDR IGES IGS IMG INDD IPA ISO ISZ JAR JOBLIB JSONL KERAS KRA LAS LAZ LLAMAFILE LWO LZ LZ4 LZH LZMA M2T M2TS M2V M4A M4B M4V MA MAT MAX MB MBTILES MDF MDS MID MIDI MKA MKV MLMODEL MOBI MOV MP3 MP4 MPA MPE MPEG MPG MSI MSIX MSIXBUNDLE MSP MSU MTS MXF NC NDJSON NEF NEMO NII NPY NPZ NRG NSP NSZ NUPKG OBJ ODP ODS ODT OGG OGM OGV ONNX OPUS ORC ORF OTF OVA OVF PAK PARQUET PB PBF PDF PICKLE PK3 PK4 PKG PKL PLJ PLY POTX PPS PPSX PPT PPTX PSB PSD PT PTH QCOW QCOW2 QT R0* R1* R2* R3* R4* R5* R6* R7* R8* R9* RA RAF RAR RDS RM RMVB RPM RTF RUN RVZ RW2 SAFETENSORS SEA SF2 SFZ SHP SIT SITX SKETCH SKP SLDASM SLDPRT SNAP SQLITE SQLITE3 STEP STL STP TAR TBZ TBZ2 TFLITE TGA TGZ TIF TIFF TLZ TORRENT TTA TTC TTF TXZ TZST UNITYPACKAGE USD USDA USDC USDZ VDB VDI VHD VHDX VMDK VOB VPK VSIX WAV WBFS WEBM WHL WIM WMA WMV WRL WTV WUA WV X3D XAPK XCF XCI XLS XLSB XLSM XLSX XZ Z Z0* ZIP ZIPX ZPR ZST ZTL"
                    };
                    resolve({ rules: rules });
                });
            },
            set: function() { return Promise.resolve(); }
        },
        onChanged: {
            addListener: function(cb) { storageListeners.push(cb); },
            removeListener: function(cb) {
                var idx = storageListeners.indexOf(cb);
                if (idx !== -1) storageListeners.splice(idx, 1);
            }
        }
    };

    var i18nShim = {
        getMessage: function(key) { return key; },
        getUILanguage: function() { return "en"; }
    };

    var bridgeObj = {
        runtime: runtimeShim,
        storage: storageShim,
        i18n: i18nShim
    };
    try {
        Object.defineProperty(window, '__opdMdmBridge', {
            value: bridgeObj,
            configurable: true,
            enumerable: false,
            writable: true
        });
    } catch (_) {
        window.__opdMdmBridge = bridgeObj;
    }
})();
